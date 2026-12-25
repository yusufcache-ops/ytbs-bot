package com.lexi.ytbsbot.ytbs

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lexi.ytbsbot.data.Settings
import com.lexi.ytbsbot.ocr.Reader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Otomatik çalışma (PC botunun ana döngüsü): her çeyrekte laptoptan okur ve YTBS'ye girer,
 * aralarda sayfayı yenileyerek oturumu canlı tutar.
 */
object Auto {
    var running by mutableStateOf(false); private set
    /** Son ekran okuması ve saati (ana ekrandaki değer kartları); elle okuma da buraya yazar. */
    var scan by mutableStateOf<com.lexi.ytbsbot.ocr.Scan?>(null); private set
    var scanAt by mutableStateOf(""); private set

    fun seen(s: com.lexi.ytbsbot.ocr.Scan) {
        scan = s
        scanAt = LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    }
    var sessionLost by mutableStateOf(false); private set
    /** Girilemeyen saatler ve son sebep (ana ekrandaki uyarı kartı). Kullanıcı kapatana kadar kalır. */
    var missed by mutableStateOf<List<String>>(emptyList()); private set
    var missedWhy by mutableStateOf(""); private set

    fun dismissMissed() { missed = emptyList(); missedWhy = ""; Alarm.stop() }

    /** Şu an süren sorun: çeyrekte okunamıyor ya da ön kontrol tutmadı. Düzelince kendiliğinden kalkar. */
    var warning by mutableStateOf(""); private set

    /** Süren sorunu göster ve alarm çal: saat kaçmadan düzeltilebilsin. */
    private fun warn(text: String) {
        if (warning.isEmpty()) app?.let { if (Settings.load(it).alarm) Alarm.start(it) }
        warning = text
    }

    /** Sorun geçti: uyarıyı kaldır; başka sebep yoksa alarmı da sustur. */
    private fun calm() {
        if (warning.isEmpty()) return
        warning = ""
        if (!sessionLost && missed.isEmpty()) Alarm.stop()
    }

    /** Bir saat girilemedi: kartı göster, alarm çal (elle girilmesi gerekir). */
    private fun miss(slot: String, why: String) {
        missed = (missed + slot).takeLast(8)
        missedWhy = why
        app?.let { if (Settings.load(it).alarm) Alarm.start(it) }
    }

    private const val READ_GAP_MS = 5_000L
    private const val KEEP_ALIVE_MS = 240_000L // PC: OTURUM_CANLI_TUT_SN
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private var app: Context? = null
    private const val SESSION_CHECK_MS = 15_000L

    fun start(ctx: Context) {
        if (running) return
        running = true
        val a = ctx.applicationContext
        app = a
        BotService.start(a) // arka planda da ayakta kalsın
        job = scope.launch { loop(a) }
    }

    fun stop() {
        if (!running) return
        running = false
        job?.cancel(); job = null
        app?.let { BotService.stop(it) }
        warning = ""
        Alarm.stop()
        Entry.note("Bot durduruldu.")
    }

    /** Eksik dilim girilirken true (Kontrol'deki "Eksiği tamamla"). */
    var filling by mutableStateOf(false); private set

    /**
     * Süresi geçmiş ama YTBS'de olmayan en yeni dilimi girer: o anki laptop okumasıyla, saat listesinden o dilimi seçerek.
     * Geçmiş dilimin gerçek değeri bilinmez; sonuç Günlük'e yazılır.
     */
    fun fillMissing(ctx: Context) {
        if (filling || Entry.busy) return
        val now = LocalDateTime.now()
        val slot = Today.missing(now).firstOrNull() ?: run { Entry.note("Eksik dilim yok."); return }
        val day = Today.date ?: return
        filling = true
        scope.launch {
            try {
                val s = Settings.load(ctx)
                val (scan, why) = readOnce(ctx)
                if (scan == null || why != null) { Entry.note("$slot tamamlanamadı: ${why ?: "okunamadı"}", LogLine.Kind.ERROR); return@launch }
                val r = Reading(scan.yg!!, scan.og!!, scan.mw!!)
                Values.check(r)?.let { Entry.note("$slot tamamlanamadı: $it", LogLine.Kind.ERROR); return@launch }
                Entry.run(r, s.kademe, s.yag, s.testMode, Today.timeOf(day, slot), backfill = true)
            } finally { filling = false }
        }
    }

    /** Önceki girişe göre ani değişim: yanlış okuma olabilir, ikinci okumayla doğrulanır (PC: SUREKLILIK_TOLERANS). */
    fun suspicious(prev: Reading?, r: Reading): Boolean {
        if (prev == null) return false
        return far(prev.yg, r.yg, 1.5) || far(prev.og, r.og, 1.0)
    }

    /** İki okuma aynı değeri mi gösteriyor? (PC: DOGRULAMA_TOLERANS; MW dalgalandığı için dahil değil.) */
    fun agrees(a: Reading, b: Reading): Boolean = !far(a.yg, b.yg, 0.5) && !far(a.og, b.og, 0.5)

    private fun far(a: String, b: String, tol: Double): Boolean {
        val x = Values.number(a) ?: return true
        val y = Values.number(b) ?: return true
        return abs(x - y) > tol + 1e-9
    }

    private const val LATE_MIN = 3            // çeyrekten en çok bu kadar dakika sonra hâlâ girilir

    /** O anın çeyreği (dakika 00, 15, 30, 45). */
    fun quarter(t: LocalDateTime): LocalDateTime = t.truncatedTo(ChronoUnit.MINUTES).withMinute(t.minute / 15 * 15)

    private suspend fun loop(ctx: Context) {
        Entry.note("Bot başlatıldı: her çeyrekte laptoptan okuyup girecek.")
        // Çeyreğin ortasında başlatıldıysa o çeyreği atla, sıradakini bekle (PC botundaki gibi)
        var done: LocalDateTime? = LocalDateTime.now().let { if (it.minute % 15 == 0) null else quarter(it) }
        var checkedFor: LocalDateTime? = null // ön kontrolü yapılan çeyrek
        var prev: Reading? = null
        var alive = SystemClock.elapsedRealtime()
        var checked = 0L
        while (scope.isActive && running) {
            val now = LocalDateTime.now()
            val q = quarter(now)
            val late = now.minute % 15
            if (q != done) {
                done = q
                val name = Values.slot(q)
                if (late > LATE_MIN) {
                    // Döngü çeyreği kaçırdı (cihaz uyudu ya da uygulama durduruldu): sessizce geçme
                    Entry.note("$name atlandı: bot zamanında çalışamadı ($late dk gecikme).", LogLine.Kind.ERROR)
                    miss(name, "Bot zamanında çalışamadı, önceki saatleri de kontrol et. Elle gir.")
                } else {
                    if (late > 0) Entry.note("$name girişi $late dk gecikmeyle başlıyor.", LogLine.Kind.WARN)
                    try { runSlot(ctx, q, prev)?.let { prev = it } }
                    catch (e: kotlinx.coroutines.CancellationException) { throw e }
                    catch (e: Exception) {
                        Entry.note("$name atlandı: beklenmeyen hata: ${e.message ?: e.javaClass.simpleName}", LogLine.Kind.ERROR)
                        miss(name, "Beklenmeyen hata, Günlük'e bak. Elle gir.")
                    }
                }
                alive = SystemClock.elapsedRealtime()
            } else if (late == PRECHECK_MIN && checkedFor != q && !Entry.busy) {
                // Çeyrekten iki dakika önce ön kontrol: okunamıyorsa saat kaçmadan haber ver
                checkedFor = q
                runCatching { preCheck(ctx, q.plusMinutes(15)) }
            } else if (late in 2..12 && SystemClock.elapsedRealtime() - alive >= KEEP_ALIVE_MS && !Entry.busy) {
                alive = SystemClock.elapsedRealtime()
                runCatching { keepAlive() }
            }
            // Oturum düşmüşken: kullanıcı giriş yaptı mı? (Sayfayı yenilemeden bakar, girişi bozmasın.)
            if (sessionLost && !Entry.busy && SystemClock.elapsedRealtime() - checked >= SESSION_CHECK_MS) {
                checked = SystemClock.elapsedRealtime()
                if (runCatching { Page.js("durum()").optBoolean("satir") }.getOrDefault(false)) restored()
            }
            delay(1000)
        }
    }

    private const val PRECHECK_MIN = 13

    /** Saat başı girişinde kademe ve yağ şart (test modu hariç). */
    private fun trafoMissing(s: Settings, slot: LocalDateTime) = slot.minute == 0 && !s.testMode && (s.kademe.isBlank() || s.yag.isBlank())

    /**
     * Değerleri bir kez okur: laptoptaki YTBS Ekran programından o anki ekran görüntüsünü alır.
     * Dönüş: okuma (yoksa null) ve tutmadıysa sebebi.
     */
    suspend fun readOnce(ctx: Context): Pair<com.lexi.ytbsbot.ocr.Scan?, String?> {
        val s = Settings.load(ctx)
        if (s.laptopHost.isBlank() || s.laptopKey.isBlank()) return null to "laptop adresi ya da anahtarı girilmemiş (Ayarlar)"
        val bmp = com.lexi.ytbsbot.ocr.Laptop.fetch(s.laptopHost, s.laptopKey).getOrElse { return null to (it.message ?: "laptopa ulaşılamadı") }
        val scan = Reader.read(bmp).also { bmp.recycle() }
        seen(scan)
        return scan to if (scan.complete) null else "okunamadı: ${scan.missing} · ${scan.seen.take(140)}"
    }

    /** Sıradaki giriş için her şey hazır mı? Değilse alarm verir; düzelince uyarı kendiliğinden kalkar. */
    private suspend fun preCheck(ctx: Context, next: LocalDateTime) {
        val name = Values.slot(next)
        var why: String? = null
        for (i in 1..3) { // tek kare yanıltmasın
            val (scan, w) = readOnce(ctx)
            why = w ?: scan?.let { Values.check(Reading(it.yg!!, it.og!!, it.mw!!)) }
            if (why == null) break
            delay(2000)
        }
        val problems = listOfNotNull(why?.take(90), "kademe ya da yağ girilmemiş".takeIf { trafoMissing(Settings.load(ctx), next) })
        if (problems.isEmpty()) { calm(); return }
        Entry.note("Ön kontrol ($name): ${problems.joinToString("; ")}", LogLine.Kind.WARN)
        warn("$name girişi için sorun var: ${problems.joinToString("; ")}. Çeyreğe kadar düzelt.")
    }

    /**
     * Bir dilim: oku, doğrula, gir. Okuma tutmazsa (ya da saat başında kademe / yağ boşsa) gecikmeli giriş
     * süresi boyunca denemeye devam eder; yarım dakikada düzelmezse alarm verir, süre dolunca saati atlar.
     */
    private suspend fun runSlot(ctx: Context, slot: LocalDateTime, prev: Reading?): Reading? {
        val name = Values.slot(slot)
        // Giriş için de süre kalsın diye gecikme sınırından biraz önce bırak
        val deadline = slot.plusMinutes(LATE_MIN.toLong()).minusSeconds(20)
        var chosen: Reading? = null
        var pending: Reading? = null // şüpheli okuma, doğrulama bekliyor
        var why = "laptoptan görüntü gelmedi"
        var noTrafo = false
        var tries = 0
        while (true) {
            tries++
            noTrafo = trafoMissing(Settings.load(ctx), slot)
            val (scan, w) = readOnce(ctx)
            if (w != null) why = w
            else if (scan != null) {
                val r = Reading(scan.yg!!, scan.og!!, scan.mw!!)
                val err = Values.check(r)
                when {
                    err != null -> why = err
                    !suspicious(prev, r) -> chosen = r
                    pending != null && agrees(pending, r) -> {
                        Entry.note("Ani değişim ikinci okumayla doğrulandı (YG ${r.yg}, OG ${r.og}).", LogLine.Kind.WARN)
                        chosen = r
                    }
                    else -> { pending = r; why = "ani değişim (YG ${r.yg}, OG ${r.og}), doğrulanıyor" }
                }
            }
            if (chosen != null && !noTrafo) break
            if (!LocalDateTime.now().isBefore(deadline)) break
            // Kademe / yağ eksikse hemen, okuma tutmuyorsa yarım dakika sonra haber ver; denemeye devam et
            if (noTrafo && chosen != null) warn("$name: kademe ya da yağ girilmemiş. Ayarlar'dan gir; ${LATE_MIN} dakika içinde girilirse bot devam eder.")
            else if (tries == 6) {
                Entry.note("$name okunamıyor ($why); ${LATE_MIN} dakikaya kadar denenecek.", LogLine.Kind.WARN)
                warn("$name değerleri okunamıyor: ${why.take(90)}. Deneniyor…")
            }
            if (noTrafo) chosen = null // değerler bayatlamasın: kademe girilince yeniden oku
            delay(READ_GAP_MS)
        }
        calm()
        if (noTrafo) {
            Entry.note("$name atlandı: saat başı için kademe ya da yağ girilmemiş.", LogLine.Kind.ERROR)
            miss(name, "Kademe ya da yağ girilmemiş. Ayarlar'dan girip bu saati elle gir."); return null
        }
        val r = chosen ?: run { Entry.note("$name atlandı: $why", LogLine.Kind.ERROR); miss(name, "Değerler okunamadı (${why.take(80)}). Elle gir."); return null }
        if (tries > 1) Entry.note("$name: okuma $tries. denemede tuttu.", LogLine.Kind.WARN)
        Entry.note("Okuma: YG ${r.yg} · OG ${r.og} · MW ${r.mw}")
        val s = Settings.load(ctx)
        return when (val res = Entry.run(r, s.kademe, s.yag, s.testMode, slot)) {
            is Result.Saved, is Result.Tested -> {
                if (sessionLost) restored()
                // Saat başı: o saatin sıcaklığı ve hava (giriş bittikten sonra, girişi bekletmeden)
                if (res is Result.Saved && slot.minute == 0) scope.launch { runCatching { Sheets.fillWeather(Sheets.place(slot).first) } }
                r
            }
            // Entry günlüğe yazdı. Saat de kaçtı: giriş yapınca hangi saatin elle girileceği kartta görünsün
            Result.LoggedOut -> { lost(logged = true); miss(name, "Oturum kapalıydı. Giriş yaptıktan sonra elle gir."); null }
            is Result.Failed -> { miss(name, res.reason); null }
        }
    }

    /**
     * Dilimler arasında ana sayfayı yeniler: oturum zaman aşımına düşmesin, düştüyse hemen görülsün.
     * Oturum ölçütü PC botundaki gibi adres: site giriş sayfasına yönlendirdiyse oturum düşmüştür.
     * Ana sayfada olup giriş satırı gelmediyse (site bazen eksik yükler) bir kez daha yeniler; alarm vermez.
     */
    private suspend fun keepAlive() {
        // Değer kağıdına hava ve sıcaklık (en çok 20 dakikada bir sorar)
        runCatching { Sheets.fillWeather(Sheets.place(LocalDateTime.now()).first, force = false) }
        if (Page.reload()) { if (sessionLost) restored(); return }
        if (Page.loadFailed()) { Entry.note("YTBS sayfası yüklenemedi (internet bağlantısı?); sıradaki girişte yeniden denenecek.", LogLine.Kind.WARN); return }
        if (!Page.atHome()) { lost(); return }
        if (Page.reload()) { if (sessionLost) restored(); return }
        if (Page.loadFailed()) return
        if (!Page.atHome()) lost()
        else Entry.note("Sayfa yenilendi ama giriş satırı gelmedi; sıradaki girişte yeniden denenecek.", LogLine.Kind.WARN)
    }

    private fun lost(logged: Boolean = false) {
        if (!sessionLost && !logged) Entry.note("YTBS oturumu düşmüş görünüyor: aşağıdaki sayfadan giriş yap.", LogLine.Kind.ERROR)
        if (!sessionLost) app?.let { if (Settings.load(it).alarm) Alarm.start(it) }
        sessionLost = true
    }

    private fun restored() {
        sessionLost = false
        Alarm.stop()
        Entry.note("Oturum tekrar açık, normal akış sürüyor.", LogLine.Kind.OK)
    }
}
