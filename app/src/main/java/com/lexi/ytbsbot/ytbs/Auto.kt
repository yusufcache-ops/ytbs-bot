package com.lexi.ytbsbot.ytbs

import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lexi.ytbsbot.data.Settings
import com.lexi.ytbsbot.ocr.Capture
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
 * Otomatik çalışma (PC botunun ana döngüsü): her çeyrekte ekrandan okur ve YTBS'ye girer,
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

    /** Bir saat girilemedi: kartı göster, alarm çal (elle girilmesi gerekir). */
    private fun miss(slot: String, why: String) {
        missed = (missed + slot).takeLast(8)
        missedWhy = why
        app?.let { if (Settings.load(it).alarm) Alarm.start(it) }
    }

    private const val READ_TRIES = 8          // PC: OKUMA_DENEME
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
        job = scope.launch { loop(a) }
    }

    fun stop() {
        if (!running) return
        running = false
        job?.cancel(); job = null
        Alarm.stop()
        Entry.note("Bot durduruldu.")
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
    private const val STALE_MS = 180_000L      // ekran bu kadar süredir değişmediyse okuma güvenilmez

    /** O anın çeyreği (dakika 00, 15, 30, 45). */
    fun quarter(t: LocalDateTime): LocalDateTime = t.truncatedTo(ChronoUnit.MINUTES).withMinute(t.minute / 15 * 15)

    private suspend fun loop(ctx: Context) {
        Entry.note("Bot başlatıldı: her çeyrekte ekrandan okuyup girecek.")
        // Çeyreğin ortasında başlatıldıysa o çeyreği atla, sıradakini bekle (PC botundaki gibi)
        var done: LocalDateTime? = LocalDateTime.now().let { if (it.minute % 15 == 0) null else quarter(it) }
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

    /** Bir dilim: oku, doğrula, gir. Giriş yapıldıysa (ya da test edildiyse) okunan değerleri döndürür. */
    private suspend fun runSlot(ctx: Context, slot: LocalDateTime, prev: Reading?): Reading? {
        val name = Values.slot(slot)
        // Başlat'a tam çeyrekte basıldıysa ekran okuma servisi henüz açılıyor olabilir: kısa süre bekle
        var waited = 0
        while (!Capture.active && waited < 10) { delay(1000); waited++ }
        if (!Capture.active) { Entry.note("$name atlandı: ekran okuma kapalı.", LogLine.Kind.ERROR); miss(name, "Ekran okuma kapalı. Elle gir."); return null }
        var chosen: Reading? = null
        var pending: Reading? = null // şüpheli okuma, doğrulama bekliyor
        var why = "ekran görüntüsü gelmedi"
        for (i in 1..READ_TRIES) {
            val age = Capture.frameAgeMs()
            val bmp = if (age > STALE_MS) null else Capture.frame()
            val scan = bmp?.let { b -> Reader.read(b).also { b.recycle() } }
            if (scan != null) seen(scan)
            if (age > STALE_MS && age != Long.MAX_VALUE) {
                // Ekran dakikalardır değişmedi: RustDesk donmuş ya da görünmüyor olabilir, eski değer girilmesin
                why = "ekran ${age / 60_000} dakikadır değişmedi (RustDesk donmuş ya da görünmüyor olabilir)"
            } else if (scan != null && scan.complete) {
                val r = Reading(scan.yg!!, scan.og!!, scan.mw!!)
                val err = Values.check(r)
                when {
                    err != null -> why = err
                    !suspicious(prev, r) -> { chosen = r; break }
                    pending != null && agrees(pending, r) -> {
                        Entry.note("Ani değişim ikinci okumayla doğrulandı (YG ${r.yg}, OG ${r.og}).", LogLine.Kind.WARN)
                        chosen = r; break
                    }
                    else -> { pending = r; why = "ani değişim (YG ${r.yg}, OG ${r.og}), doğrulanıyor" }
                }
            } else if (scan != null) {
                why = "okunamadı: ${scan.missing} · ${scan.seen.take(140)}"
            }
            if (i < READ_TRIES) delay(READ_GAP_MS)
        }
        val r = chosen ?: run { Entry.note("$name atlandı: $why", LogLine.Kind.ERROR); miss(name, "Değerler okunamadı (${why.take(80)}). Elle gir."); return null }
        Entry.note("Okuma: YG ${r.yg} · OG ${r.og} · MW ${r.mw}")
        val s = Settings.load(ctx)
        return when (val res = Entry.run(r, s.kademe, s.yag, s.testMode, slot)) {
            is Result.Saved, is Result.Tested -> { if (sessionLost) restored(); r }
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
