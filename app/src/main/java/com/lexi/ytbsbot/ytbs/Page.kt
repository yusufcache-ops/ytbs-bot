package com.lexi.ytbsbot.ytbs

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import kotlin.coroutines.resume

/** Uygulama içindeki YTBS sayfası. Tek örnek; ekran değişse de oturum kaybolmasın diye uygulama boyunca yaşar. */
@SuppressLint("SetJavaScriptEnabled", "StaticFieldLeak")
object Page {
    const val HOME = "https://ytbs.teias.gov.tr/ytbs/YTBSAnaSayfa.jsf"

    private var web: WebView? = null
    private var helpers = ""
    @Volatile var loading = false; private set

    fun view(ctx: Context): WebView = web ?: WebView(ctx.applicationContext).also { w ->
        helpers = ctx.assets.open("ytbs.js").bufferedReader().readText()
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.loadWithOverviewMode = true
        w.settings.useWideViewPort = true
        w.settings.builtInZoomControls = true
        w.settings.displayZoomControls = false
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) { loading = true }
            override fun onPageFinished(view: WebView, url: String?) {
                loading = false
                CookieManager.getInstance().flush() // oturum çerezi kalıcı olsun
            }
        }
        w.loadUrl(HOME)
        web = w
    }

    private fun w(): WebView = web ?: error("YTBS sayfası açık değil")

    /** Sayfada JS çalıştırır; yardımcılar yoksa önce ekler. Sonucu JSON nesnesi olarak döndürür. */
    suspend fun js(call: String): JSONObject {
        val raw = eval("(function(){ if(!window.YB){ $helpers } return YB.$call; })()")
        // evaluateJavascript metni JSON dizesi olarak döndürür: önce dizeyi aç, sonra nesneyi
        val text = runCatching { org.json.JSONTokener(raw).nextValue() as? String }.getOrNull() ?: return JSONObject()
        return runCatching { JSONObject(text) }.getOrElse { JSONObject() }
    }

    private suspend fun eval(code: String): String = suspendCancellableCoroutine { c ->
        w().evaluateJavascript(code) { c.resume(it ?: "null") }
    }

    /** Ana sayfayı yeniden yükler (F5 değil: kayıt sonrası sayfa POST sonucudur). */
    suspend fun reload(timeoutMs: Long = 20_000): Boolean {
        w().loadUrl(HOME)
        delay(300)
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (!loading && js("durum()").optBoolean("satir")) return true
            delay(300)
        }
        return false
    }

    /** Bekleyen ajax istekleri bitene kadar bekler. */
    suspend fun ajaxIdle(timeoutMs: Long = 8000): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (js("durum()").optBoolean("ajaxBos", true)) return true
            delay(100)
        }
        return false
    }

    /** Odaklı kutuya gerçek tuş basışlarıyla yazar (Selenium send_keys gibi); seçili metni değiştirir. */
    fun type(text: String) {
        val v = w(); v.requestFocus()
        if (text.isEmpty()) {
            key(v, KeyEvent.KEYCODE_DEL)
            return
        }
        val map = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD)
        val events = map.getEvents(text.toCharArray())
        if (events != null) events.forEach { v.dispatchKeyEvent(it) }
        else text.forEach { ch -> map.getEvents(charArrayOf(ch))?.forEach { v.dispatchKeyEvent(it) } }
    }

    private fun key(v: WebView, code: Int) {
        val t = SystemClock.uptimeMillis()
        v.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_DOWN, code, 0))
        v.dispatchKeyEvent(KeyEvent(t, t, KeyEvent.ACTION_UP, code, 0))
    }
}
