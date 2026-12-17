package com.lexi.ytbsbot.ytbs

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import com.lexi.ytbsbot.MainActivity
import com.lexi.ytbsbot.R

/**
 * Bot çalışırken açık duran ön plan servisi: uygulama arka plana alınsa ya da ekran kapansa da
 * Android botu durdurmasın diye. Kendi başına iş yapmaz; döngü [Auto] içinde çalışır.
 */
class BotService : Service() {
    private var lock: PowerManager.WakeLock? = null
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var shown = ""
    /** Bildirimdeki durumu güncel tutar (son giriş, sıradaki saat); metin değişmedikçe dokunmaz. */
    private val tick = object : Runnable {
        override fun run() {
            val text = status(Entry.last, java.time.LocalDateTime.now())
            if (text != shown) (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(ID, notification(text))
            handler.postDelayed(this, 20_000)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val n = notification(status(Entry.last, java.time.LocalDateTime.now()))
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID, n)
        if (!Auto.running) { stopSelf(); return START_NOT_STICKY }
        handler.removeCallbacks(tick); handler.postDelayed(tick, 20_000)
        // Ekran kapalıyken de işlemci uyumasın: çeyrek saatler kaçmasın
        if (lock == null) lock = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytbsbot:bot")
            .apply { setReferenceCounted(false); acquire() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        lock?.let { if (it.isHeld) it.release() }
        lock = null
        super.onDestroy()
    }

    private fun notification(text: String): Notification {
        shown = text
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Bot çalışıyor", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("YTBS Bot çalışıyor")
            .setContentText(text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).build()
    }

    companion object {
        private const val CHANNEL = "bot"
        private const val ID = 8

        /** Bildirim metni: son girişin sonucu ve sıradaki giriş saati. */
        fun status(last: Entry.Last?, now: java.time.LocalDateTime): String {
            val next = Values.slot(Auto.quarter(now).plusMinutes(15))
            val son = when (last?.result) {
                null -> return "Sıradaki giriş $next"
                is Result.Saved -> "kaydedildi"
                is Result.Tested -> "test edildi"
                is Result.Failed, Result.LoggedOut -> "girilemedi"
            }
            return "Son ${last.slot} $son · Sıradaki $next"
        }

        /** Bot başlarken çağrılır (uygulama ekrandayken); açılamazsa sebebi Günlük'e yazılır. */
        fun start(ctx: Context) {
            runCatching { ctx.startForegroundService(Intent(ctx, BotService::class.java)) }
                .onFailure { Entry.note("Arka plan servisi açılamadı (${it.message?.take(60)}); uygulama ekranda açık kalsın.", LogLine.Kind.WARN) }
        }

        fun stop(ctx: Context) { runCatching { ctx.stopService(Intent(ctx, BotService::class.java)) } }
    }
}
