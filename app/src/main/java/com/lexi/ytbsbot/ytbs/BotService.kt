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

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (Build.VERSION.SDK_INT >= 34) startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(ID, notification())
        if (!Auto.running) { stopSelf(); return START_NOT_STICKY }
        // Ekran kapalıyken de işlemci uyumasın: çeyrek saatler kaçmasın
        if (lock == null) lock = (getSystemService(POWER_SERVICE) as PowerManager).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ytbsbot:bot")
            .apply { setReferenceCounted(false); acquire() }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        lock?.let { if (it.isHeld) it.release() }
        lock = null
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Bot çalışıyor", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("YTBS Bot çalışıyor")
            .setContentText("15 dakikada bir okuyup giriyor. Açmak için dokun.").setContentIntent(open).setOngoing(true).build()
    }

    companion object {
        private const val CHANNEL = "bot"
        private const val ID = 8

        /** Bot başlarken çağrılır (uygulama ekrandayken); açılamazsa sebebi Günlük'e yazılır. */
        fun start(ctx: Context) {
            runCatching { ctx.startForegroundService(Intent(ctx, BotService::class.java)) }
                .onFailure { Entry.note("Arka plan servisi açılamadı (${it.message?.take(60)}); uygulama ekranda açık kalsın.", LogLine.Kind.WARN) }
        }

        fun stop(ctx: Context) { runCatching { ctx.stopService(Intent(ctx, BotService::class.java)) } }
    }
}
