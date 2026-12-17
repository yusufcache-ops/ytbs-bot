package com.lexi.ytbsbot.ocr

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.Display
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.lexi.ytbsbot.R

/** Ekran okumanın durumu ve son kare. */
object Capture {
    var active by mutableStateOf(false); internal set
    @Volatile internal var grabber: (() -> Bitmap?)? = null
    /** Son karenin geldiği an (elapsedRealtime). Ekran değişmedikçe yeni kare gelmez. */
    @Volatile internal var lastFrameAt = 0L

    /** Son kare kaç ms önce geldi; hiç gelmediyse çok büyük. */
    fun frameAgeMs(): Long = if (lastFrameAt == 0L) Long.MAX_VALUE else android.os.SystemClock.elapsedRealtime() - lastFrameAt

    fun start(ctx: Context, permission: Intent) {
        ctx.startForegroundService(Intent(ctx, CaptureService::class.java).putExtra(CaptureService.EXTRA_DATA, permission))
    }

    fun stop(ctx: Context) { ctx.stopService(Intent(ctx, CaptureService::class.java)) }

    /** Ekranın o anki görüntüsü; okuma kapalıysa ya da henüz kare gelmediyse null. */
    fun frame(): Bitmap? = grabber?.invoke()
}

/**
 * Ekranı (ya da izin penceresinde seçilen tek uygulamayı) sanal ekrana yansıtır ve son kareyi tutar.
 * Android ekran yakalamayı yalnızca ön plan servisinde izin verir.
 */
class CaptureService : Service() {
    private var projection: MediaProjection? = null
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var last: Image? = null
    private val lock = Any()
    private val thread = HandlerThread("ekran-okuma").apply { start() }
    private val handler = Handler(thread.looper)
    private var dpi = 320

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }
        if (projection != null) return START_NOT_STICKY // zaten açık
        startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        try {
            val mp = (getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).getMediaProjection(Activity.RESULT_OK, data)
                ?: error("izin alınamadı")
            val dm = DisplayMetrics()
            @Suppress("DEPRECATION")
            (getSystemService(DISPLAY_SERVICE) as DisplayManager).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(dm)
            dpi = dm.densityDpi
            mp.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopSelf() }
                // Tek uygulama paylaşıldığında kare o uygulamanın boyutuna uysun
                override fun onCapturedContentResize(width: Int, height: Int) { if (width > 0 && height > 0) resize(width, height) }
            }, handler)
            val r = newReader(dm.widthPixels, dm.heightPixels)
            display = mp.createVirtualDisplay("ytbs-okuma", dm.widthPixels, dm.heightPixels, dpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, handler)
            projection = mp
            Capture.grabber = ::grab
            Capture.active = true
            note("Ekran okuma açıldı: ${dm.widthPixels}x${dm.heightPixels}")
        } catch (e: Exception) {
            com.lexi.ytbsbot.ytbs.Entry.note("Ekran okuma başlatılamadı: ${e.message}", com.lexi.ytbsbot.ytbs.LogLine.Kind.ERROR)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun makeReader(w: Int, h: Int): ImageReader {
        val r = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({ src ->
            val img = runCatching { src.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            synchronized(lock) { last?.close(); last = img }
            Capture.lastFrameAt = android.os.SystemClock.elapsedRealtime()
        }, handler)
        return r
    }

    private fun newReader(w: Int, h: Int): ImageReader = makeReader(w, h).also { reader = it }

    private fun resize(w: Int, h: Int) {
        val d = display ?: return
        val old = reader
        if (old != null && old.width == w && old.height == h) return // boyut aynı: okuyucuyu boşuna yenileme
        note("Okunan ekranın boyutu değişti: ${w}x$h")
        val r = makeReader(w, h)
        // Önce sanal ekranı yeni yüzeye geçir, sonra eskisini kapat (kapalı yüzeye çizilmesin)
        d.resize(w, h, dpi)
        d.surface = r.surface
        reader = r
        synchronized(lock) { last?.close(); last = null }
        old?.close()
    }

    /** Son kareyi kopyalar (kare tutulmaya devam eder: ekran değişmedikçe yenisi gelmez). */
    private fun grab(): Bitmap? = synchronized(lock) {
        val img = last ?: return null
        try {
            val p = img.planes[0]
            val w = p.rowStride / p.pixelStride // satır dolgusu dahil genişlik
            val full = Bitmap.createBitmap(w, img.height, Bitmap.Config.ARGB_8888)
            val buf = p.buffer
            buf.rewind()
            val need = p.rowStride * img.height
            if (buf.remaining() >= need) full.copyPixelsFromBuffer(buf)
            else {
                // Bazı cihazlarda son satırın dolgusu arabellekte yoktur; eksik kalan kısmı sıfırla tamamla
                // (yoksa kopyalama "arabellek yetersiz" hatası verir ve hiç kare alınamaz)
                val tmp = java.nio.ByteBuffer.allocate(need)
                tmp.put(buf); tmp.rewind()
                full.copyPixelsFromBuffer(tmp)
            }
            if (w == img.width) full else Bitmap.createBitmap(full, 0, 0, img.width, img.height).also { full.recycle() }
        } catch (e: Throwable) {
            val msg = "Kare alınamadı: ${e.javaClass.simpleName}: ${e.message?.take(80)}"
            if (msg != lastGrabError) { lastGrabError = msg; android.os.Handler(android.os.Looper.getMainLooper()).post { com.lexi.ytbsbot.ytbs.Entry.note(msg, com.lexi.ytbsbot.ytbs.LogLine.Kind.ERROR) } }
            null
        }
    }
    private var lastGrabError = ""

    override fun onDestroy() {
        Capture.active = false
        Capture.grabber = null
        Capture.lastFrameAt = 0L
        runCatching { display?.release() }
        runCatching { projection?.stop() }
        synchronized(lock) { last?.close(); last = null }
        runCatching { reader?.close() }
        thread.quitSafely()
        super.onDestroy()
    }

    private fun note(text: String) {
        android.os.Handler(android.os.Looper.getMainLooper()).post { com.lexi.ytbsbot.ytbs.Entry.note(text) }
    }

    private fun notification(): Notification {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Ekran okuma", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_stat).setContentTitle("YTBS Bot ekranı okuyor")
            .setContentText("RustDesk'teki değerler okunuyor").setOngoing(true).build()
    }

    companion object {
        const val EXTRA_DATA = "izin"
        private const val CHANNEL = "ekran-okuma"
        private const val ID = 7
    }
}
