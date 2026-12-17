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
        // Masaüstü Chrome gibi tanıt: PC'de çalışan sayfa düzeni gelsin (tarayıcıdaki "Masaüstü sitesi")
        val chrome = Regex("Chrome/[\\d.]+").find(w.settings.userAgentString)?.value ?: "Chrome/131.0.0.0"
        w.settings.userAgentString = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
        CookieManager.getInstance().setAcceptCookie(true)
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, true)
        w.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) { loading = true }
            override fun onPageFinished(view: WebView, url: String?) {
                loading = false
                CookieManager.getInstance().flush() // oturum çerezi kalıcı olsun
                if (url?.contains("YTBSAnaSayfa", true) == true) view.postDelayed({ probe(view) }, 3000)
            }
        }
        // Sayfanın kendi JS hataları Günlük'e düşsün (boş sayfa teşhisi)
        w.webChromeClient = object : android.webkit.WebChromeClient() {
            override fun onConsoleMessage(m: android.webkit.ConsoleMessage): Boolean {
                if (m.messageLevel() == android.webkit.ConsoleMessage.MessageLevel.ERROR) {
                    val t = "Sayfa hatası: ${m.message().take(140)} (${m.sourceId().substringAfterLast('/').take(30)}:${m.lineNumber()})"
                    if (t != lastError) { lastError = t; Entry.note(t, LogLine.Kind.WARN) }
                }
                return true
            }
        }
        w.loadUrl(HOME)
        web = w
    }

    private var lastError = ""

    /** Ana sayfa açıldı ama giriş satırı yoksa sayfanın durumunu Günlük'e yazar. */
    private fun probe(v: WebView) {
        val code = "(function(){var q=function(s){return document.querySelectorAll(s).length};var r=false,t=document.querySelectorAll('tr');" +
            "for(var i=0;i<t.length;i++){if(!t[i].querySelector('tr')&&t[i].querySelectorAll('input[type=text]').length>=10){r=true;break}}" +
            "return JSON.stringify({r:r,w:window.innerWidth,k:q('input[type=text]'),s:q('tr'),f:q('iframe,frame,object,embed'),m:(document.body?document.body.innerText.length:0),u:location.pathname})})()"
        v.evaluateJavascript(code) { raw ->
            val o = runCatching { JSONObject(org.json.JSONTokener(raw).nextValue() as String) }.getOrNull() ?: return@evaluateJavascript
            if (!o.optBoolean("r") && o.optString("u").contains("YTBSAnaSayfa", true))
                Entry.note("Giriş satırı yok · genişlik ${o.optInt("w")}, kutu ${o.optInt("k")}, satır ${o.optInt("s")}, çerçeve ${o.optInt("f")}, metin ${o.optInt("m")}", LogLine.Kind.WARN)
        }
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
