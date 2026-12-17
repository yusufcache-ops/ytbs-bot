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

    private suspend fun loop(ctx: Context) {
        Entry.note("Bot başlatıldı: her çeyrekte ekrandan okuyup girecek.")
        var done: LocalDateTime? = null
        var prev: Reading? = null
        var alive = SystemClock.elapsedRealtime()
        var checked = 0L
        while (scope.isActive && running) {
            val now = LocalDateTime.now()
            val slot = now.truncatedTo(ChronoUnit.MINUTES)
            if (now.minute % 15 == 0 && slot != done) {
                done = slot
                runCatching { runSlot(ctx, slot, prev) }
                    .onSuccess { if (it != null) prev = it }
                    .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it; Entry.note("Beklenmeyen hata: ${it.message}", LogLine.Kind.ERROR) }
                alive = SystemClock.elapsedRealtime()
            } else if (now.minute % 15 in 2..12 && SystemClock.elapsedRealtime() - alive >= KEEP_ALIVE_MS && !Entry.busy) {
                alive = SystemClock.elapsedRealtime()
                keepAlive()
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
        if (!Capture.active) { Entry.note("$name atlandı: ekran okuma kapalı.", LogLine.Kind.ERROR); miss(name, "Ekran okuma kapalı."); return null }
        var chosen: Reading? = null
        var pending: Reading? = null // şüpheli okuma, doğrulama bekliyor
        var why = "ekran görüntüsü gelmedi"
        for (i in 1..READ_TRIES) {
            val scan = Capture.frame()?.let { Reader.read(it) }
            if (scan != null) seen(scan)
            if (scan != null && scan.complete) {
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
        val r = chosen ?: run { Entry.note("$name atlandı: $why", LogLine.Kind.ERROR); miss(name, "Değerler okunamadı: ${why.take(90)}"); return null }
        Entry.note("Okuma: YG ${r.yg} · OG ${r.og} · MW ${r.mw}")
        val s = Settings.load(ctx)
        return when (val res = Entry.run(r, s.kademe, s.yag, s.testMode, slot)) {
            is Result.Saved, is Result.Tested -> { if (sessionLost) restored(); r }
            Result.LoggedOut -> { lost(logged = true); null } // Entry günlüğe yazdı
            is Result.Failed -> { miss(name, res.reason); null }
        }
    }

    /** Dilimler arasında ana sayfayı yeniler: oturum zaman aşımına düşmesin, düştüyse hemen görülsün. */
    private suspend fun keepAlive() {
        val ok = runCatching { Page.reload() }.getOrNull() ?: return
        if (ok) { if (sessionLost) restored() } else lost()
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
