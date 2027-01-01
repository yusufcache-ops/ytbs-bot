package com.lexi.ytbsbot.ytbs

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/** Günlük ekranda görünen satır. */
data class LogLine(val time: String, val text: String, val kind: Kind, val day: String = "") {
    enum class Kind { INFO, OK, WARN, ERROR }

    /** Dosyadaki tek satır: gün, saat, tür, metin (sekmeyle ayrılmış). */
    fun encode(): String = listOf(day, time, kind.name, text.replace('\t', ' ').replace('\n', ' ')).joinToString("\t")

    companion object {
        fun decode(line: String): LogLine? {
            val p = line.split('\t', limit = 4)
            if (p.size < 4) return null
            val k = Kind.entries.firstOrNull { it.name == p[2] } ?: return null
            return LogLine(p[1], p[3], k, p[0])
        }
    }
}

/** Bir girişin sonucu. */
sealed interface Result {
    data class Saved(val slot: String) : Result
    data class Tested(val slot: String) : Result
    data class Failed(val reason: String) : Result
    data object LoggedOut : Result
}

/** YTBS'ye bir dilimlik giriş: PC botundaki ytbs girişinin adımları. */
object Entry {
    val log = mutableStateListOf<LogLine>()
    var busy by mutableStateOf(false); private set

    /** Son girişin özeti (ana ekrandaki "Son giriş" satırı). */
    data class Last(val slot: String, val r: Reading, val result: Result)
    var last by mutableStateOf<Last?>(null); private set

    private const val TRIES = 3
    private val hm = DateTimeFormatter.ofPattern("HH:mm:ss")

    private const val KEEP = 500
    private val dm = DateTimeFormatter.ofPattern("dd.MM")
    private var file: java.io.File? = null

    /** Günlüğü dosyadan yükler; bundan sonra her satır dosyaya da yazılır (uygulama kapansa da kalır). */
    fun init(ctx: android.content.Context) { if (file == null) attach(ctx.filesDir) }

    /** Günlük dosyasını bu klasöre bağlar ve içindekileri yükler. */
    internal fun attach(dir: java.io.File) {
        val f = java.io.File(dir, "gunluk.tsv")
        file = f
        log.clear()
        runCatching {
            if (!f.exists()) return@runCatching
            val all = f.readLines()
            val lines = all.takeLast(KEEP)
            if (all.size > KEEP * 2) f.writeText(lines.joinToString("\n", postfix = "\n")) // dosya büyümesin
            log.addAll(lines.mapNotNull { LogLine.decode(it) }.reversed())
        }
    }

    /** Günlüğü temizler (dosyayla birlikte). */
    fun clear() {
        log.clear()
        runCatching { file?.delete() }
    }

    fun today(): String = LocalDateTime.now().format(dm)

    fun note(text: String, kind: LogLine.Kind = LogLine.Kind.INFO) {
        val now = LocalDateTime.now()
        val line = LogLine(now.format(hm), text, kind, now.format(dm))
        log.add(0, line)
        runCatching { file?.appendText(line.encode() + "\n") }
        while (log.size > KEEP) log.removeAt(log.lastIndex)
    }

    suspend fun run(okunan: Reading, kademe: String, yag: String, test: Boolean, now: LocalDateTime = LocalDateTime.now(), backfill: Boolean = false): Result {
        val r = okunan.copy(mw = Values.positive(okunan.mw)) // eksi MW YTBS'ye artı girilir
        if (busy) return Result.Failed("Önceki giriş sürüyor")
        busy = true
        Page.quiet(true) // yazarken ekran klavyesi açılmasın
        try {
            val res = try { doRun(r, kademe, yag, test, now, backfill) }
            catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { note("Beklenmeyen hata: ${e.message ?: e.javaClass.simpleName}", LogLine.Kind.ERROR); Result.Failed("Beklenmeyen hata, Günlük'e bak.") }
            last = Last(Values.slot(now), r, res)
            // Saat başı girişi YTBS'de doğrulandıysa değer kağıdına da yaz
            if (res is Result.Saved) Today.mark(now)
            if (res is Result.Saved && now.minute / 15 == 0) runCatching { Sheets.record(now, r, kademe, yag) }
            return res
        } finally { busy = false; Page.quiet(false) }
    }

    private suspend fun doRun(r: Reading, kademe: String, yag: String, test: Boolean, now: LocalDateTime, backfill: Boolean): Result {
        val slot = Values.slot(now)
        val started = android.os.SystemClock.elapsedRealtime()
        fun took() = "${(android.os.SystemClock.elapsedRealtime() - started + 500) / 1000} sn"
        var hourly = now.minute / 15 == 0
        var boxes = Values.boxes(r, hourly, kademe, yag)
        note("$slot girişi başlıyor (YG ${r.yg}, OG ${r.og}, MW ${r.mw}${if (hourly) ", kademe ${kademe.ifBlank { "boş" }}, yağ ${yag.ifBlank { "boş" }}" else ""})${if (test) " · test" else ""}")
        if (hourly && (kademe.isBlank() || yag.isBlank())) {
            if (!test) {
                note("Saat başı: Ayarlar'da kademe ya da yağ boş, giriş yapılmadı.", LogLine.Kind.ERROR)
                return Result.Failed("Kademe ya da yağ girilmemiş. Ayarlar'dan girip tekrar dene.")
            }
            note("Saat başı: Ayarlar'da kademe ya da yağ boş (testte bu kutular boş bırakılır).", LogLine.Kind.WARN)
        }

        // 1) Giriş satırı var mı? Yoksa sayfayı yükle; yine yoksa oturum düşmüş
        if (!Page.js("durum()").optBoolean("satir")) {
            note("Giriş satırı yok, sayfa yeniden yükleniyor…", LogLine.Kind.WARN)
            if (!Page.reload() && !Page.reload()) {
                note("YTBS oturumu düşmüş görünüyor. Sayfadan giriş yap.", LogLine.Kind.ERROR)
                return Result.LoggedOut
            }
        }
        // 2) Seçili dilim eskiyse ya da satır doluysa temiz sayfa
        var d = Page.js("durum()")
        val selected = d.optString("secili").takeIf { it.isNotBlank() && it != "null" }
        if ((selected != null && selected != slot && !test && !backfill) || d.optBoolean("dolu")) {
            note("Sayfa eski kalmış (seçili ${selected ?: "?"}), yenileniyor…", LogLine.Kind.WARN)
            if (!Page.reload()) return Result.Failed("Sayfa yenilenemedi")
        }

        // 2b) Sayfada takılı kalmış bir istek varsa (site yanıt vermemiş) temiz sayfayla başla:
        // PrimeFaces istekleri sıraya koyar; takılı istek varken "+" isteği de sırada bekler ve kayıt yapılmaz.
        if (!Page.ajaxIdle(4000)) {
            note("Sayfa meşgul (${Page.ajaxState()}), yenileniyor…", LogLine.Kind.WARN)
            if (!Page.reload()) return Result.Failed("Sayfa yenilenemedi")
        }

        // 2d) Eksik dilim: saat listesinden o dilimi seç
        if (backfill) {
            val why = Page.selectSlot(slot)
            if (why != null) { note("$slot seçilemedi: $why", LogLine.Kind.ERROR); return Result.Failed("$slot saat listesinde seçilemedi: $why") }
            note("$slot saat listesinden seçildi (eksik dilim).")
        }

        // 2c) Testte "+" basılmadığı için sayfada seçili saat, o anki saatten farklı olabilir (ör. saat 00:51, seçili 01:00).
        // Kademe ve yağ sayfadaki saate göre denensin: seçili saat saat başıysa yazılır, değilse yazılmaz.
        if (test) {
            val sel = Page.js("durum()").optString("secili").takeIf { it.isNotBlank() && it != "null" }
            if (sel != null && Values.hourly(sel) != hourly) {
                hourly = Values.hourly(sel)
                boxes = Values.boxes(r, hourly, kademe, yag)
                note(if (!hourly) "Test: sayfada seçili saat $sel, saat başı değil; kademe ve yağ yazılmayacak."
                    else if (kademe.isBlank() || yag.isBlank()) "Test: sayfada seçili saat $sel (saat başı) ama Ayarlar'da kademe ya da yağ boş; bu kutular boş kalacak."
                    else "Test: sayfada seçili saat $sel (saat başı); kademe $kademe ve yağ $yag da yazılacak.", LogLine.Kind.INFO)
            }
        }

        // 3) Kutuları tek tek yaz ve doğrula
        var ok = false
        // Site isteklerini bitirmiyorsa her kutuda uzun beklemek girişi dakikalarca uzatır: ilk zaman aşımından
        // sonra kısa bekle. Kutular kaydetmeden önce topluca yeniden okunduğu için güvenlik azalmaz.
        var slow = false
        suspend fun settle(ms: Long) { if (!Page.ajaxIdle(if (slow) 700 else ms)) { if (!slow) note("Sayfa isteklerini bitirmiyor (${Page.ajaxState()}); beklemeler kısaltıldı.", LogLine.Kind.WARN); slow = true } }
        for (attempt in 1..TRIES) {
            settle(5000)
            val bad = mutableListOf<Int>()
            d = Page.js("durum()")
            val info = d.optJSONArray("kutular")
            if (info == null || info.length() < 10) { note("Giriş satırı bulunamadı (deneme $attempt)", LogLine.Kind.WARN); delay(2000); continue }
            for (i in 0 until 10) {
                val want = boxes[i]
                if (info.getJSONObject(i).optBoolean("kilitli")) {
                    if (want.isNotEmpty()) {
                        val name = if (i == 6) "Kademe" else if (i == 7) "Yağ" else "Kutu ${i + 1}"
                        if (test) note("$name kutusu kilitli, \"$want\" yazılamadı (seçili saat, saat başı olmayabilir). Testte atlandı.", LogLine.Kind.WARN)
                        else { note("$name kutusu kilitli ama \"$want\" yazılması gerekiyor.", LogLine.Kind.ERROR); bad += i }
                    }
                    continue
                }
                if (!writeBox(i, want)) bad += i
                settle(5000)
                delay(150)
            }
            Page.js("birak()")
            // Son kontrol: kutular yazıldıktan sonra site satırı yenileyip bir değeri silmiş olabilir.
            // Kaydetmeden önce on kutuyu birlikte yeniden oku (kademe ve yağ dahil).
            if (bad.isEmpty()) {
                settle(5000); delay(300)
                val now2 = Page.js("durum()").optJSONArray("kutular")
                if (now2 == null || now2.length() < 10) bad += 0
                else for (i in 0 until 10) {
                    val o = now2.getJSONObject(i)
                    if (o.optBoolean("kilitli")) continue // kilitli kutular yukarıda ele alındı
                    if (!Values.same(o.optString("deger"), boxes[i])) {
                        val name = listOf("YG", "kutu 2", "eksi MW", "kutu 4", "MW", "MWh", "Kademe", "Yağ", "MW (33 kV)", "OG")[i]
                        note("$name sonradan değişmiş: yazılan \"${boxes[i]}\", kutuda \"${o.optString("deger")}\".", LogLine.Kind.WARN)
                        bad += i
                    }
                }
            }
            if (bad.isEmpty()) { ok = true; break }
            note("Doğrulanamayan kutular: $bad (deneme $attempt)", LogLine.Kind.WARN)
            if (attempt < TRIES) { delay(5000L * attempt); Page.reload() }
        }
        if (!ok) { note("Değerler doğrulanamadı, \"+\" düğmesine basılmadı.", LogLine.Kind.ERROR); return Result.Failed("Kutular yazılamadı") }

        // 4) Dilim doğrulama
        val sel = Page.js("durum()").optString("secili").takeIf { it.isNotBlank() && it != "null" }
        if (sel == null && !test) { note("Seçili dilim okunamadı, \"+\" düğmesine basılmadı.", LogLine.Kind.ERROR); return Result.Failed("Dilim okunamadı") }
        if (sel != null && sel != slot) {
            if (!test) { note("Yanlış dilim! Seçili $sel, beklenen $slot. \"+\" düğmesine basılmadı.", LogLine.Kind.ERROR); return Result.Failed("Yanlış dilim") }
            note("Seçili $sel, beklenen $slot (testte bilgi).", LogLine.Kind.WARN)
        }
        if (test) { note("Test: kutular dolduruldu ve doğrulandı, \"+\" düğmesine basılmadı (${took()}).", LogLine.Kind.OK); return Result.Tested(slot) }

        // 5) Kaydet, tabloda doğrula, sayfayı yenile
        val k = Page.js("kaydet()")
        if (!k.optBoolean("ok")) { note("\"+\" düğmesine basılamadı: ${k.optString("neden")}", LogLine.Kind.ERROR); return Result.Failed("Kaydedilemedi") }
        Page.ajaxIdle(10_000); delay(3000)
        // Önce o anki tabloda ara; yoksa sayfayı yenileyip bir kez daha bak (PC botundaki gibi)
        var verified = verify(slot, boxes, tries = 5)
        Page.reload()
        if (verified == null) verified = verify(slot, boxes, tries = 3)
        return when (verified) {
            true -> { note("$slot kaydedildi ve tabloda doğrulandı (${took()}).", LogLine.Kind.OK); Result.Saved(slot) }
            false -> { note("$slot satırı sitede FARKLI değerlerle kayıtlı! Elle kontrol et.", LogLine.Kind.ERROR); Result.Failed("Satır sitede farklı değerlerle kayıtlı, kontrol et.") }
            null -> { note("$slot satırı kayıt sonrası tabloda bulunamadı. Elle kontrol et.", LogLine.Kind.ERROR); Result.Failed("Kayıt tabloda doğrulanamadı, kontrol et.") }
        }
    }

    /** Tabloda dilimin satırını bulup değerleri karşılaştırır: true uyumlu, false farklı, null satır yok. */
    private suspend fun verify(slot: String, boxes: List<String>, tries: Int): Boolean? {
        repeat(tries) { n ->
            val rec = Page.js("kayit('$slot')")
            val got = rec.optJSONArray("degerler")
            if (rec.optBoolean("bulundu") && got != null) return (0 until 10).all { i -> boxes[i].isBlank() || Values.same(got.optString(i), boxes[i]) }
            if (n < tries - 1) delay(2000)
        }
        return null
    }

    /** Kutuyu odaklayıp gerçek tuşlarla yazar; olmazsa doğrudan yazar. Geri okuyup doğrular. */
    private suspend fun writeBox(i: Int, want: String): Boolean {
        if (Page.js("odakla($i)").optBoolean("ok")) {
            delay(80); Page.type(want); delay(150)
            if (Values.same(Page.js("deger($i)").optString("deger"), want)) return true
        }
        Page.js("zorlaYaz($i, ${org.json.JSONObject.quote(want)})")
        delay(150)
        return Values.same(Page.js("deger($i)").optString("deger"), want)
    }
}
