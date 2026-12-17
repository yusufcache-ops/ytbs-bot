package com.lexi.ytbsbot.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.lexi.ytbsbot.ytbs.Values
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/** Ekrandaki yazıdan çıkan değerler; bulunamayan ya da birden fazla aday çıkan değer null. */
data class Scan(val yg: String?, val og: String?, val mw: String?, val seen: String) {
    val complete get() = yg != null && og != null && mw != null
}

/** SCADA ekranındaki yazıyı okur ve YG / OG / MW değerlerini birimine ve aralığına göre seçer (konumdan bağımsız). */
object Reader {
    // "159,65 kV", "11,1 MW"; "MVAr" ve "A" eşleşmez
    private val VALUE = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*(kV|MW)(?![A-Za-z])""", RegexOption.IGNORE_CASE)

    fun parse(text: String): Scan {
        val yg = linkedSetOf<String>(); val og = linkedSetOf<String>(); val mw = linkedSetOf<String>()
        val seen = mutableListOf<String>()
        for (m in VALUE.findAll(text)) {
            val v = Values.normalize(m.groupValues[1]) ?: continue
            val n = Values.number(v) ?: continue
            val unit = m.groupValues[2].lowercase()
            seen += "$v ${m.groupValues[2]}"
            if (unit == "kv") { if (n in 120.0..175.0) yg += v else if (n in 25.0..40.0) og += v }
            else if (n in 0.0..40.0) mw += v
        }
        return Scan(yg.singleOrNull(), og.singleOrNull(), mw.singleOrNull(), seen.joinToString(" · "))
    }

    private val client by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    /** Görüntüdeki yazıyı tanır. Tanıma başarısızsa boş sonuç döner. */
    suspend fun read(bmp: Bitmap): Scan = suspendCancellableCoroutine { c ->
        client.process(InputImage.fromBitmap(bmp, 0))
            .addOnSuccessListener { if (c.isActive) c.resume(parse(it.text)) }
            .addOnFailureListener { if (c.isActive) c.resume(Scan(null, null, null, "tanıma hatası: ${it.message}")) }
    }
}
