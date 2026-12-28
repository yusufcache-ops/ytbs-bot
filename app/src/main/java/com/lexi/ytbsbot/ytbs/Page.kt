package com.lexi.ytbsbot.ytbs

import android.annotation.SuppressLint
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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

/**
 * Bot yazarken ekran klavyesi açılmasın diye: [quiet] açıkken WebView kendini yazı alanı olarak bildirmez,
 * Android de klavye göstermez. Tuşlar yine sayfaya gider (fiziksel klavye gibi). Sen elle yazarken klavye normal açılır.
 */
private class QuietWebView(ctx: Context) : WebView(ctx) {
    var quiet = false
    override fun onCheckIsTextEditor(): Boolean = if (quiet) false else super.onCheckIsTextEditor()
    override fun onCreateInputConnection(outAttrs: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection? =
        if (quiet) null else super.onCreateInputConnection(outAttrs)
}

/** Uygulama içindeki YTBS sayfası. Tek örnek; ekran değişse de oturum kaybolmasın diye uygulama boyunca yaşar. */
@SuppressLint("SetJavaScriptEnabled", "StaticFieldLeak")
object Page {
    const val HOME = "https://ytbs.teias.gov.tr/ytbs/YTBSAnaSayfa.jsf"

    /**
     * Açılır liste (Merkez, TM, saat) ve tarih kutularına dokununca klavye açılmasın.
     * Klavye açılınca sayfanın görünen alanı değişiyor, YTBS de bunu "boyut değişti" sayıp listeyi hemen kapatıyor.
     */
    private const val LISTE_KLAVYESIZ = """(function(){ if (window.__ybListe) return; window.__ybListe = 1;
      var S = '.ui-selectonemenu input, .ui-selectonemenu-filter, .ui-selectcheckboxmenu input, .ui-selectcheckboxmenu-filter, .ui-calendar input, .ui-datepicker input, .hasDatepicker';
      function kapat(e) { var t = e.target; if (t && t.matches && t.matches(S)) t.setAttribute('inputmode', 'none'); }
      function dokun(e) { var k = e.target && e.target.closest && e.target.closest('.ui-selectonemenu, .ui-selectcheckboxmenu, .ui-calendar, .ui-datepicker');
        if (k) { var l = k.querySelectorAll('input'); for (var i = 0; i < l.length; i++) l[i].setAttribute('inputmode', 'none'); }
        var f = document.querySelectorAll('.ui-selectonemenu-filter, .ui-selectcheckboxmenu-filter'); for (var j = 0; j < f.length; j++) f[j].setAttribute('inputmode', 'none'); }
      document.addEventListener('pointerdown', dokun, true); document.addEventListener('touchstart', dokun, true); document.addEventListener('focusin', kapat, true);
    })()"""

    private var web: QuietWebView? = null
    private var helpers = ""
    @Volatile var loading = false; private set
    /** Açık sayfa giriş sayfası mı (şifre kutusu var)? Ana ekrandaki "Giriş" şeridi buna göre görünür. */
    var atLogin by androidx.compose.runtime.mutableStateOf(false); private set
    /** YTBS ana sayfası açık mı (ana ekrandaki "YTBS açık / kapalı" çipi)? null: henüz yüklenmedi. */
    var ytbsOk by androidx.compose.runtime.mutableStateOf<Boolean?>(null); private set
    /** Görünür sayfa yüklenemediyse sebebi (ağ hatası), yoksa "". */
    var loadError by androidx.compose.runtime.mutableStateOf(""); private set

    fun view(ctx: Context): WebView = web ?: QuietWebView(ctx.applicationContext).also { w ->
        helpers = ctx.assets.open("ytbs.js").bufferedReader().readText()
        // Yükseklik "içeriğe göre" kalırsa WebView sayfaya ekran yüksekliğini 0 bildirir;
        // YTBS'nin ekran yüksekliğine göre boyutlanan ölçüm tablosu görünmez olur (satırlar sayfada vardır ama çizilmez).
        w.layoutParams = android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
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
            override fun onReceivedError(view: WebView, req: android.webkit.WebResourceRequest, err: android.webkit.WebResourceError) {
                if (req.isForMainFrame) { loadError = err.description?.toString() ?: "bağlantı hatası"; ytbsOk = false }
            }
            override fun onPageFinished(view: WebView, url: String?) {
                loading = false
                CookieManager.getInstance().flush() // oturum çerezi kalıcı olsun
                view.evaluateJavascript(LISTE_KLAVYESIZ, null)
                view.evaluateJavascript("!!document.querySelector('input[type=password]')") {
                    atLogin = it == "true"
                    val failed = url == null || url.startsWith("chrome-error") || url.startsWith("about:")
                    ytbsOk = !failed && !atLogin && url?.substringBefore('?')?.substringBefore(';')?.endsWith("/ytbs/YTBSAnaSayfa.jsf", true) == true
                    if (!failed) loadError = ""
                }
                if (url?.contains("YTBSAnaSayfa", true) == true) {
                    view.postDelayed({ probe(view) }, 8000) // tablo sayfadan sonra gelebilir
                    view.postDelayed({ syncSheet(view) }, 4000); view.postDelayed({ syncSheet(view) }, 12_000)
                }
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
        val code = "(function(){var q=function(s){return document.querySelectorAll(s).length};var r=null,t=document.querySelectorAll('tr');" +
            "for(var i=0;i<t.length;i++){if(!t[i].querySelector('tr')&&t[i].querySelectorAll('input[type=text]').length>=10){r=t[i];break}}" +
            "var fr=[].slice.call(document.querySelectorAll('iframe,frame')).map(function(f){return (f.getAttribute('src')||'-').split('?')[0].split('/').pop().slice(0,24)+' '+f.offsetWidth+'x'+f.offsetHeight}).join(', ');" +
            "return JSON.stringify({r:!!r,rh:r?Math.round(r.getBoundingClientRect().height):-1,w:window.innerWidth,h:window.innerHeight,k:q('input[type=text]'),s:q('tr'),f:fr,m:(document.body?document.body.innerText.length:0),u:location.pathname})})()"
        v.evaluateJavascript(code) { raw ->
            val o = runCatching { JSONObject(org.json.JSONTokener(raw).nextValue() as String) }.getOrNull() ?: return@evaluateJavascript
            if (!o.optString("u").contains("YTBSAnaSayfa", true)) return@evaluateJavascript
            val size = "ekran ${o.optInt("w")}x${o.optInt("h")}"
            when {
                !o.optBoolean("r") -> Entry.note("Giriş satırı yok · $size, kutu ${o.optInt("k")}, satır ${o.optInt("s")}, metin ${o.optInt("m")}, çerçeve: ${o.optString("f").ifBlank { "yok" }}", LogLine.Kind.WARN)
                o.optInt("rh") <= 0 || o.optInt("h") <= 0 -> Entry.note("Giriş satırı var ama görünmüyor · $size, satır yüksekliği ${o.optInt("rh")}", LogLine.Kind.WARN)
            }
        }
    }

    /** Tablodaki saat başı kayıtlarını değer kağıdına aktarır (elle girilenler dahil, eski bot sistemi gibi). */
    private fun syncSheet(view: WebView) {
        view.evaluateJavascript("(function(){ if(!window.YB){ $helpers } return YB.tablo ? YB.tablo() : '{}'; })()") { raw ->
            runCatching {
                val text = org.json.JSONTokener(raw).nextValue() as? String ?: return@runCatching
                val o = JSONObject(text)
                val a = o.optJSONArray("satirlar") ?: return@runCatching
                val rows = (0 until a.length()).map { i -> a.getJSONArray(i).let { r -> (0 until r.length()).map { r.getString(it) } } }
                Sheets.syncSite(o.optString("tarih"), rows)
                val tumu = o.optJSONArray("tumu")
                val d = runCatching { java.time.LocalDate.parse(o.optString("tarih"), java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")) }.getOrNull()
                if (d != null && tumu != null) Today.update(d, (0 until tumu.length()).map { tumu.getString(it) }.toSet())
            }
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
        // Eski sayfayı işaretle: yeni sayfa gelene kadar "giriş satırı var" sanılmasın (ağ yavaşken eski sayfa bir süre durur)
        runCatching { eval("window.YB_ESKI=1") }
        loading = true
        w().loadUrl(HOME)
        delay(300)
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (!loading) { val d = js("durum()"); if (!d.optBoolean("eski") && d.optBoolean("satir")) return true }
            delay(300)
        }
        return false
    }

    /** Sayfa hiç yüklenemedi mi (internet yok, sunucuya ulaşılamadı)? */
    suspend fun loadFailed(): Boolean = js("durum()").optString("url").let { it.isBlank() || it.startsWith("chrome-error") || it.startsWith("about:") }

    /** Şu an ana sayfada mıyız? Oturum düşünce site giriş sayfasına yönlendirir (PC botundaki ölçüt). */
    suspend fun atHome(): Boolean = js("durum()").optString("url").substringBefore('?').substringBefore(';').endsWith("/ytbs/YTBSAnaSayfa.jsf", ignoreCase = true)

    /** Giriş satırında [slot] dilimini seçer (eksiği tamamlamak için). Olmadıysa sebebi, olduysa null. */
    suspend fun selectSlot(slot: String): String? {
        val r = js("zamanSec('$slot')")
        if (!r.optBoolean("ok")) return r.optString("neden").ifBlank { "saat seçilemedi" }
        delay(600); ajaxIdle(6000)
        val sel = js("durum()").optString("secili")
        return if (sel == slot) null else "saat listesi $slot yerine ${sel.ifBlank { "?" }} gösteriyor"
    }

    /**
     * Sayfa ölçeği (YTBS bölümündeki düğmeler). Sayfanın içine dokunulmaz: tarayıcı penceresi 1/ölçek kadar büyük
     * açılır ve ekranda ölçek kadar küçültülür. Böylece site kendi düzenini bozulmadan daha geniş ve uzun bir ekrana
     * yerleştirir (tablo kendi kaydırma alanını doğru hesaplar). Değer saklanır.
     */
    var scale by androidx.compose.runtime.mutableFloatStateOf(1f); private set
    private var scaleLoaded = false
    private fun prefs(c: Context) = c.getSharedPreferences("sayfa", Context.MODE_PRIVATE)
    /** Uygulama açılınca saklanan ölçeği yükler. */
    fun loadScale(c: Context) { if (!scaleLoaded) { scaleLoaded = true; scale = prefs(c).getFloat("olcek", 1f).coerceIn(MIN_SCALE, MAX_SCALE) } }
    private fun applyScale(z: Float) {
        scale = z.coerceIn(MIN_SCALE, MAX_SCALE)
        web?.let { prefs(it.context).edit().putFloat("olcek", scale).apply() }
    }
    const val MIN_SCALE = 0.4f
    const val MAX_SCALE = 1.6f
    fun zoomIn() = applyScale(scale * 1.15f)
    fun zoomOut() = applyScale(scale / 1.15f)

    /** Sayfanın tamamı genişliğe sığsın: içerik genişliği pencereye oranlanır. */
    fun fit() {
        val v = web ?: return
        v.evaluateJavascript("(function(){ var d = document.documentElement;" +
            " return window.innerWidth / Math.max(d.scrollWidth, document.body ? document.body.scrollWidth : 0); })()") { r ->
            val f = r?.toFloatOrNull()
            if (f != null && f > 0f && f.isFinite()) applyScale(scale * f)
        }
    }

    /** Sayfayı yeniden yükler (ana ekrandaki yenile; ağ hatasından sonra). */
    fun retry() { loadError = ""; web?.loadUrl(HOME) }

    /** Giriş sayfasındaki kullanıcı adı ve şifre kutularını doldurur. Olmadıysa sebebi, olduysa null. */
    suspend fun fillLogin(user: String, pass: String): String? {
        val r = js("girisDoldur(${JSONObject.quote(user)}, ${JSONObject.quote(pass)})")
        return if (r.optBoolean("ok")) null else r.optString("neden").ifBlank { "giriş kutuları doldurulamadı" }
    }

    /** Bekleyen ajax istekleri bitene kadar bekler. */
    suspend fun ajaxIdle(timeoutMs: Long = 8000): Boolean {
        val end = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < end) {
            if (js("ajax()").optBoolean("bos", true)) return true
            delay(100)
        }
        return false
    }

    /** Bekleyen isteklerin kısa özeti (teşhis): "2 istek, kuyruk dolu". */
    suspend fun ajaxState(): String = js("ajax()").let { "${it.optInt("istek")} istek, kuyruk ${if (it.optBoolean("kuyruk")) "dolu" else "boş"}" }

    /**
     * Bot yazmaya başlarken açılır, bitince kapanır: bu sürede klavye açılmaz.
     * Açılırken klavye zaten açıksa (sen bir kutuya dokunmuştun) kapatılır.
     */
    fun quiet(on: Boolean) {
        val v = web ?: return
        if (v.quiet == on) return
        v.quiet = on
        // Bitince kutulardaki "klavye açma" işaretini kaldır (yazarken ytbs.js odakla() koyar)
        if (!on) v.evaluateJavascript("(function(){ if(window.YB && YB.serbest){ YB.serbest(); } })()", null)
        val imm = v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        imm.restartInput(v)
        if (on) imm.hideSoftInputFromWindow(v.windowToken, 0)
    }

    /** Odaklı kutuya gerçek tuş basışlarıyla yazar (Selenium send_keys gibi); seçili metni değiştirir. */
    fun type(text: String) {
        val v = w(); v.requestFocus()
        if (web?.quiet == true) // yine de açılmaya kalkarsa kapat
            (v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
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
