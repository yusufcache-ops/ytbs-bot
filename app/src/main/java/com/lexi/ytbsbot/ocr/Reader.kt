package com.lexi.ytbsbot.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.lexi.ytbsbot.ytbs.Values
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.max
import kotlin.math.min

/** Ekrandaki yazıdan çıkan değerler; bulunamayan, birden fazla aday çıkan ya da iki okumada farklı çıkan değer null. */
data class Scan(val yg: String?, val og: String?, val mw: String?, val seen: String,
    /** Tanıyıcının bu değerler için bildirdiği güven, yüzde (bilinmiyorsa null). */
    val ygC: Int? = null, val ogC: Int? = null, val mwC: Int? = null) {
    val complete get() = yg != null && og != null && mw != null
    val missing get() = listOfNotNull("YG".takeIf { yg == null }, "OG".takeIf { og == null }, "MW".takeIf { mw == null }).joinToString(", ")
}

/** Tanınan bir sözcük ve ekrandaki yeri. */
data class Word(val text: String, val left: Int, val top: Int, val bottom: Int, val conf: Float? = null)

/**
 * SCADA ekranındaki yazıyı okur ve YG / OG / MW değerlerini birimine ve aralığına göre seçer (konumdan bağımsız).
 * Her kare iki kez okunur: olduğu gibi ve yeşil yazı ayıklanıp büyütülmüş haliyle. İki okuma çelişirse değer alınmaz.
 */
object Reader {
    // "159,07 kV", "11,0 MW"; "MVAr" ve "A" eşleşmez. Virgülün ya da k ile V'nin çevresinde boşluk olabilir.
    // Ondalık kısım şart: SCADA değerleri hep ondalıklı. Böylece ekrandaki başka yazılar değer sanılmaz
    // (YTBS tablosundaki "33 kV NİZİP OSB" başlığı, kendi ekranımızdaki "%97 MW" gibi).
    private val VALUE = Regex("""(?<![\d.,])(\d{1,3}\s?[.,]\s?\d{1,2})\s*(k\s?V|MW)(?![A-Za-z])""", RegexOption.IGNORE_CASE)

    fun parse(text: String): Scan {
        val yg = linkedSetOf<String>(); val og = linkedSetOf<String>(); val mw = linkedSetOf<String>()
        val seen = mutableListOf<String>()
        for (m in VALUE.findAll(text)) {
            val v = Values.normalize(m.groupValues[1]) ?: continue
            val n = Values.number(v) ?: continue
            val kv = m.groupValues[2].startsWith("k", ignoreCase = true)
            seen += "$v ${if (kv) "kV" else "MW"}"
            if (kv) { if (n in 120.0..175.0) yg += v else if (n in 25.0..40.0) og += v }
            else if (n in 0.0..40.0) mw += v
        }
        return Scan(yg.singleOrNull(), og.singleOrNull(), mw.singleOrNull(), seen.joinToString(" · "))
    }

    /**
     * Sözcükleri ekrandaki satırlarına dizer (aynı hizadakiler soldan sağa). Tanıyıcı sayıları ve birimleri
     * ayrı sütunlar halinde verebilir; böylece "159,07" ile yanındaki "kV" yine yan yana gelir.
     */
    fun layout(words: List<Word>): String {
        val rows = mutableListOf<MutableList<Word>>()
        for (w in words.sortedBy { it.top + it.bottom }) {
            val c = (w.top + w.bottom) / 2
            val row = rows.lastOrNull()?.takeIf { r -> val f = r.first(); c in f.top..f.bottom || (f.top + f.bottom) / 2 in w.top..w.bottom }
            if (row != null) row += w else rows += mutableListOf(w)
        }
        return rows.joinToString("\n") { r -> r.sortedBy { it.left }.joinToString(" ") { it.text } }
    }

    /** İki okumayı birleştirir: ikisi de bulduysa aynı olmalı, yalnız biri bulduysa o alınır. */
    fun combine(a: Scan, b: Scan?): Scan {
        if (b == null) return a
        val notes = mutableListOf<String>()
        fun pick(name: String, x: String?, y: String?): String? = when {
            x != null && y != null && !Values.same(x, y) -> { notes += "$name çelişkili ($x / $y)"; null }
            else -> y ?: x
        }
        val yg = pick("YG", a.yg, b.yg); val og = pick("OG", a.og, b.og); val mw = pick("MW", a.mw, b.mw)
        fun low(x: Int?, y: Int?): Int? = if (x != null && y != null) min(x, y) else x ?: y
        return Scan(yg, og, mw, (notes + listOf("düz: ${a.seen.ifBlank { "yok" }}", "ayıklanmış: ${b.seen.ifBlank { "yok" }}")).joinToString(" · "),
            yg?.let { low(a.ygC, b.ygC) }, og?.let { low(a.ogC, b.ogC) }, mw?.let { low(a.mwC, b.mwC) })
    }

    /** Değerin geçtiği sözcüğün güveni (yüzde). Sözcük "159,07" ya da "159,07kV" olabilir. */
    fun confidence(words: List<Word>, value: String?): Int? {
        val d = value?.filter { it.isDigit() }?.takeIf { it.isNotEmpty() } ?: return null
        return words.filter { w -> w.conf != null && w.text.filter { it.isDigit() } == d }.minOfOrNull { it.conf!! }?.let { (it * 100).toInt().coerceIn(0, 100) }
    }

    /**
     * Yeşil yazıyı ayıklar: beyaz zemine siyah yazı, yeşil alanın çerçevesine kırpılmış ve büyütülmüş.
     * SCADA değerleri siyah kutuda küçük yeşil rakamlar; tanıyıcı büyük ve sade yazıyı daha iyi okur. Yeşil yoksa null.
     */
    fun isolate(bmp: Bitmap): Bitmap? {
        val w = bmp.width; val h = bmp.height
        val px = IntArray(w * h)
        bmp.getPixels(px, 0, w, 0, 0, w, h)
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (y in 0 until h) {
            val row = y * w
            for (x in 0 until w) {
                val p = px[row + x]
                val s = ((p shr 8) and 255) - max((p shr 16) and 255, p and 255) // yeşillik
                if (s > 70) { if (x < x0) x0 = x; if (x > x1) x1 = x; if (y < y0) y0 = y; if (y > y1) y1 = y }
                val v = 255 - min(255, max(0, s) * 255 / 110)
                px[row + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        if (x1 < 0) return null
        x0 = max(0, x0 - 8); y0 = max(0, y0 - 8); x1 = min(w - 1, x1 + 8); y1 = min(h - 1, y1 + 8)
        val cw = x1 - x0 + 1; val ch = y1 - y0 + 1
        val crop = Bitmap.createBitmap(cw, ch, Bitmap.Config.ARGB_8888)
        crop.setPixels(px, y0 * w + x0, w, 0, 0, cw, ch)
        val k = when { max(cw, ch) * 3 <= 3600 -> 3; max(cw, ch) * 2 <= 4096 -> 2; else -> 1 }
        if (k == 1) return crop
        // Ara görüntüyü hemen bırak: her okumada onlarca MB birikmesin
        return Bitmap.createScaledBitmap(crop, cw * k, ch * k, true).also { if (it !== crop) crop.recycle() }
    }

    private val client by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    private suspend fun recognize(bmp: Bitmap): Scan = suspendCancellableCoroutine { c ->
        client.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { t ->
                val words = t.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { e ->
                    e.boundingBox?.let { Word(e.text, it.left, it.top, it.bottom, e.confidence) }
                }
                val s = parse(layout(words))
                if (c.isActive) c.resume(s.copy(ygC = confidence(words, s.yg), ogC = confidence(words, s.og), mwC = confidence(words, s.mw)))
            }
            .addOnFailureListener { if (c.isActive) c.resume(Scan(null, null, null, "tanıma hatası: ${it.message}")) }
    }

    /** Kareyi iki yoldan okur ve sonuçları birleştirir. */
    suspend fun read(bmp: Bitmap): Scan {
        val plain = recognize(bmp)
        val clean = withContext(Dispatchers.Default) { runCatching { isolate(bmp) }.getOrNull() }
        val second = clean?.let { c -> recognize(c).also { if (c !== bmp) c.recycle() } }
        return combine(plain, second)
    }
}
