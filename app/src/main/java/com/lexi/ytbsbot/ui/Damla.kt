package com.lexi.ytbsbot.ui

import android.content.Intent
import android.provider.Settings as SysSettings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.async
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.lexi.ytbsbot.BuildConfig
import com.lexi.ytbsbot.R
import com.lexi.ytbsbot.data.Account
import com.lexi.ytbsbot.data.Accounts
import com.lexi.ytbsbot.data.Settings
import com.lexi.ytbsbot.ocr.Laptop
import com.lexi.ytbsbot.update.UpdateState
import com.lexi.ytbsbot.update.Updater
import com.lexi.ytbsbot.ytbs.Alarm
import com.lexi.ytbsbot.ytbs.Auto
import com.lexi.ytbsbot.ytbs.Entry
import com.lexi.ytbsbot.ytbs.LogLine
import com.lexi.ytbsbot.ytbs.Page
import com.lexi.ytbsbot.ytbs.Result
import com.lexi.ytbsbot.ytbs.Sheet
import com.lexi.ytbsbot.ytbs.Sheets
import com.lexi.ytbsbot.ytbs.Today
import com.lexi.ytbsbot.ytbs.Values
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/*
 * "Tek damla" arayüzü (Claude Design: YTBS Bot: Tek damla). Tablet yatay, 1280×800 tasarım ölçüsü:
 * ekran ne olursa olsun bu ölçü ekrana sığacak şekilde büyütülür ya da küçültülür.
 * Ortadaki cam damla, seçilen bölüme göre büyüyüp panele dönüşür.
 */

// Renkler (tasarımdaki değerler)
private val Zemin = Color(0xFFE3ECED)
private val Yazi = Color(0xFF12262B)
private val Soluk = Color(0xFF3F5358)
private val Koyu2 = Color(0xFF2B4146)
private val Petrol = Color(0xFF0B6E78)
private val PetrolKoyu = Color(0xFF084F57)
private val Turuncu = Color(0xFFA34A00)
private val TuruncuHalka = Color(0xFFC2560C)
private val Kirmizi = Color(0xFF9B1C31)
private val Gri = Color(0xFF8FA5A9)
private val Beyaz62 = Color.White.copy(alpha = 0.62f)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val Figtree = FontFamily(
    listOf(300, 400, 500, 600).map { w ->
        Font(R.font.figtree, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)

private fun ts(size: Int, weight: Int = 400, color: Color = Yazi, line: Int = 0, spacing: TextUnit = TextUnit.Unspecified) = TextStyle(
    fontFamily = Figtree, fontSize = size.sp, fontWeight = FontWeight(weight), color = color,
    lineHeight = if (line > 0) line.sp else TextUnit.Unspecified, letterSpacing = spacing,
    fontFeatureSettings = "tnum",
)

/** SVG yolundan çizgi simgesi (tasarımdaki simgeler). */
private val iconCache = HashMap<String, ImageVector>()
private fun svg(d: String, box: Float, stroke: Float = 2.2f): ImageVector = iconCache.getOrPut("$d|$box|$stroke") {
    ImageVector.Builder(defaultWidth = box.dp, defaultHeight = box.dp, viewportWidth = box, viewportHeight = box).apply {
        addPath(pathData = addPathNodes(d), fill = null, stroke = SolidColor(Color.Black), strokeLineWidth = stroke,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
    }.build()
}

private object Ik {
    const val ok = "M4 10.5l4 4 8-9"
    const val un = "M10 4v7M10 15.500v.1"
    const val x = "M5 5l10 10M15 5L5 15"
    const val don = "M16 6A7 7 0 1 0 17 11M16.500 2.500V6.500H12.500"
    const val ileri = "M8 4l6 6-6 6"
    const val geri = "M12 4l-6 6 6 6"
    const val kilit = "M5 9h10v8H5zM7 9V6.500a3 3 0 0 1 6 0V9"
    const val iyi = "M3.5 9.5l3.600 3.500 7.400-8"
    const val kotu = "M9 3.500v6.500M9 14.300v.1"
    const val indir = "M10 3v11M5 9.500l5 5 5-5M4 17.500h12"
}

enum class Ekran(val tab: Int) { Ana(0), Kontrol(0), Giris(0), Elle(0), Degerler(1), Gunluk(2), Ytbs(3), Ayarlar(4), Kullanicilar(4), Kisi(4), Guncelleme(4), Izinler(4) }
private enum class Durum { Calisiyor, Duraklatildi, Koptu, Oturum }

/** Damlanın her bölümdeki ölçüsü: genişlik, yükseklik, üst, köşe (tasarımdaki "olcu"). */
private fun olcu(e: Ekran): List<Int> = when (e) {
    Ekran.Ana -> listOf(300, 300, 230, 150)
    Ekran.Kontrol -> listOf(560, 420, 170, 48)
    Ekran.Giris -> listOf(560, 440, 160, 48)
    Ekran.Elle -> listOf(640, 460, 150, 48)
    Ekran.Ayarlar -> listOf(1000, 548, 132, 48)
    Ekran.Kisi -> listOf(560, 500, 156, 48)
    Ekran.Guncelleme -> listOf(640, 500, 156, 48)
    Ekran.Izinler -> listOf(640, 452, 170, 48)
    else -> listOf(1152, 548, 132, 48)
}

/** YTBS ekranı açıkken klavye sahneyi küçültmesin: küçülme sayfaya "boyut değişti" der, YTBS açılır listeleri (tarih, TM) hemen kapatır. */
private var ytbsEkranda by mutableStateOf(false)

/** Tasarım ölçüsündeki sahneyi ekrana sığdırır. */
@Composable
fun DamlaApp() {
    Box(Modifier.fillMaxSize().background(Zemin)) {
        BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding().then(if (ytbsEkranda) Modifier else Modifier.imePadding()), contentAlignment = Alignment.Center) {
            val k = min(maxWidth.value / 1280f, maxHeight.value / 800f)
            val d = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(d.density * k, 1f)) {
                Box(Modifier.requiredSize(1280.dp, 800.dp)) { Sahne() }
            }
        }
        UpdatePrompt()
    }
}

@Composable
private fun Sahne() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var ekran by rememberSaveable { mutableStateOf(Ekran.Ana) }
    SideEffect { ytbsEkranda = ekran == Ekran.Ytbs }
    var onceki by remember { mutableIntStateOf(0) }
    var kulDon by remember { mutableStateOf(Ekran.Ayarlar) }
    fun git(e: Ekran) { onceki = ekran.tab; ekran = e }
    BackHandler(enabled = ekran != Ekran.Ana) {
        git(when (ekran) { Ekran.Kullanicilar -> kulDon; Ekran.Kisi -> Ekran.Kullanicilar; Ekran.Guncelleme, Ekran.Izinler -> Ekran.Ayarlar; else -> Ekran.Ana })
    }

    var ayar by remember { mutableStateOf(Settings.load(ctx)) }
    fun ayarla(n: Settings) { n.save(ctx); ayar = n }

    val durum = when {
        Auto.sessionLost || Page.atLogin -> Durum.Oturum
        Laptop.ok == false -> Durum.Koptu
        !Auto.running -> Durum.Duraklatildi
        else -> Durum.Calisiyor
    }

    // Bot çalışmıyorken de laptop durumunu yarım dakikada bir yokla (çip ve "koptu" hali)
    LaunchedEffect(Unit) {
        while (true) {
            val s = Settings.load(ctx)
            if (!Auto.running && s.laptopHost.isNotBlank() && s.laptopKey.isNotBlank()) runCatching { Laptop.check(s.laptopHost, s.laptopKey) }
            delay(30_000)
        }
    }

    // Saniyelik saat yalnızca onu okuyan parçaları yeniden çizer
    val saat = remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { saat.value = LocalDateTime.now(); delay(1000) } }
    val dakika by remember { derivedStateOf { saat.value.withSecond(0).withNano(0) } }

    // Başarılı girişte halka dalgası ve kısa "Girildi"
    val halka = remember { Animatable(0f) }
    var girildi by remember { mutableStateOf(false) }
    val son = Entry.last
    LaunchedEffect(son) {
        if (son?.result is Result.Saved) {
            girildi = true
            launch { halka.snapTo(0f); halka.animateTo(1f, tween(1500)) }
            delay(1400); girildi = false
        }
    }

    val eksikler = Today.missing(dakika)
    val ana = ekran == Ekran.Ana

    // Arka plan
    Canvas(Modifier.fillMaxSize()) {
        drawRect(Zemin)
        drawOval(Brush.radialGradient(listOf(Color(0xFFA9D6DA), Color(0x00A9D6DA)), center = Offset(330.dp.toPx(), 640.dp.toPx()), radius = 560.dp.toPx()),
            topLeft = Offset((330 - 560).dp.toPx(), (640 - 420).dp.toPx()), size = androidx.compose.ui.geometry.Size(1120.dp.toPx(), 840.dp.toPx()))
        drawOval(Brush.radialGradient(listOf(Color(0xFFF7DFC2), Color(0x00F7DFC2)), center = Offset(1010.dp.toPx(), 130.dp.toPx()), radius = 480.dp.toPx()),
            topLeft = Offset((1010 - 480).dp.toPx(), (130 - 360).dp.toPx()), size = androidx.compose.ui.geometry.Size(960.dp.toPx(), 720.dp.toPx()))
        listOf(290 to 0.75f, 385 to 0.6f, 500 to 0.48f, 640 to 0.36f).forEachIndexed { i, (r, a) ->
            drawCircle(Color.White.copy(alpha = a), radius = r.dp.toPx(), center = Offset(640.dp.toPx(), 380.dp.toPx()), style = Stroke((2f - i * 0.27f).dp.toPx()))
        }
    }
    // Halka dalgası
    if (halka.value in 0.001f..0.999f) Box(Modifier.offset(490.dp, 230.dp).size(300.dp).graphicsLayer {
        val v = halka.value; scaleX = 1f + 2.4f * v; scaleY = scaleX; alpha = 1f - v
    }.border(3.dp, Color.White, CircleShape))

    Baslik(ekran, durum, eksikler, ana)

    // Yan değerler ve halka (yalnızca ana ekranda)
    val yan by animateFloatAsState(if (ana) 1f else 0f, if (ana) tween(500, 120) else tween(220), label = "yan")
    if (yan > 0.01f) {
        YanDegerler(yan, ayar, dakika)
        Box(Modifier.offset(420.dp, 160.dp).size(440.dp).graphicsLayer { alpha = yan; val s = 1f + 0.35f * (1f - yan); scaleX = s; scaleY = s }) { GunHalkasi(dakika) }
    }

    // Damla
    val o = olcu(ekran)
    val yay = spring<Dp>(dampingRatio = 0.72f, stiffness = 260f)
    val w by animateDpAsState(o[0].dp, yay, label = "w")
    val h by animateDpAsState(o[1].dp, yay, label = "h")
    val y by animateDpAsState(o[2].dp, yay, label = "y")
    val r by animateDpAsState(o[3].dp, yay, label = "r")
    val sekil = RoundedCornerShape(r)
    Box(Modifier.offset(640.dp - w / 2, y).size(w, h).shadow(28.dp, sekil, ambientColor = Color(0x52123C44), spotColor = Color(0x52123C44))
        .clip(sekil).background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.84f)),
            start = Offset(0f, 0f), end = Offset(Float.POSITIVE_INFINITY, Float.POSITIVE_INFINITY)))
        .border(1.dp, Color.White.copy(alpha = 0.7f), sekil)) {
        if (ana || durum == Durum.Calisiyor) Su(ana && durum == Durum.Calisiyor, saat)
        Panel(ekran == Ekran.Ana, 300, 300) { DamlaIci(durum, saat, girildi, eksikler) { git(Ekran.Kontrol) } }
        Panel(ekran == Ekran.Kontrol, 560, 420) { KontrolPaneli(ayar, ::ayarla, eksikler, { git(Ekran.Ana) }, { git(Ekran.Giris) }) { git(Ekran.Elle) } }
        Panel(ekran == Ekran.Elle, 640, 460) { ElleGiris(ayar) { git(Ekran.Kontrol) } }
        Panel(ekran == Ekran.Giris, 560, 440) { KademeYag(ayar, { ayarla(it); git(Ekran.Ana) }) { git(Ekran.Ana) } }
        Panel(ekran == Ekran.Degerler, 1152, 548) { DegerlerPaneli() }
        Panel(ekran == Ekran.Gunluk, 1152, 548) { GunlukPaneli() }
        Panel(ekran == Ekran.Ytbs, 1152, 548) { YtbsPaneli { kulDon = Ekran.Ytbs; git(Ekran.Kullanicilar) } }
        Panel(ekran == Ekran.Ayarlar, 1000, 548) {
            AyarlarPaneli(ayar, ::ayarla, { git(Ekran.Giris) }, { kulDon = Ekran.Ayarlar; git(Ekran.Kullanicilar) }, { git(Ekran.Guncelleme) }, { git(Ekran.Izinler) })
        }
        var duzenlenen by remember { mutableStateOf<Int?>(null) }
        Panel(ekran == Ekran.Kullanicilar, 1152, 548) { KullanicilarPaneli({ git(kulDon) }) { i -> duzenlenen = i; git(Ekran.Kisi) } }
        Panel(ekran == Ekran.Kisi, 560, 500) { KisiPaneli(duzenlenen) { git(Ekran.Kullanicilar) } }
        Panel(ekran == Ekran.Guncelleme, 640, 500) { GuncellemePaneli { git(Ekran.Ayarlar) } }
        Panel(ekran == Ekran.Izinler, 640, 452) { IzinlerPaneli { git(Ekran.Ayarlar) } }
    }

    // YTBS sayfası: hep yerinde durur (bot onunla çalışır); yalnızca YTBS bölümünde görünür
    val webGor by animateFloatAsState(if (ekran == Ekran.Ytbs) 1f else 0f, if (ekran == Ekran.Ytbs) tween(360, 220) else tween(120), label = "web")
    Box(Modifier.offset(424.dp, 225.dp).size(760.dp, 423.dp).graphicsLayer { alpha = webGor }
        .clip(RoundedCornerShape(bottomStart = 30.dp, bottomEnd = 30.dp))) {
        // Ölçek: pencere 1/ölçek büyüklüğünde yerleşir, ekranda ölçek kadar küçültülür (dokunuşlar da buna göre çevrilir)
        LaunchedEffect(Unit) { Page.loadScale(ctx) }
        val z = Page.scale
        AndroidView(factory = { c -> Page.view(c).also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
            update = {
                it.visibility = if (ekran == Ekran.Ytbs) android.view.View.VISIBLE else android.view.View.INVISIBLE
                it.pivotX = 0f; it.pivotY = 0f; it.scaleX = z; it.scaleY = z
            },
            modifier = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize((760 / z).dp, (423 / z).dp))
        if (Page.loadError.isNotBlank() && ekran == Ekran.Ytbs) Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(360.dp)) {
                Text("Sayfa açılamadı", style = ts(17, 600, line = 26))
                Text("${Page.loadError}. İnternet bağlantısını ya da siteyi kontrol et, sonra yenile.", style = ts(17, color = Soluk, line = 26), textAlign = TextAlign.Center)
            }
        }
    }

    // Eylem düğmesi (sorun halleri ve eksik satır)
    val eylem: Triple<String, Color, () -> Unit>? = when {
        Alarm.ringing && Auto.missed.isNotEmpty() -> Triple("Alarmı sustur", Turuncu) { Auto.dismissMissed() }
        Alarm.ringing -> Triple("Alarmı sustur", Turuncu) { Alarm.stop() }
        durum == Durum.Koptu -> Triple("Yeniden bağlan", Turuncu) { scope.launch { val s = Settings.load(ctx); runCatching { Laptop.check(s.laptopHost, s.laptopKey) } } }
        durum == Durum.Oturum -> Triple("YTBS girişini aç", Turuncu) { git(Ekran.Ytbs) }
        durum == Durum.Duraklatildi -> Triple("Botu başlat", Petrol) { Auto.start(ctx) }
        eksikler.isNotEmpty() && !Auto.filling -> Triple("${eksikler.first()} eksik, tamamla", Turuncu) { Auto.fillMissing(ctx) }
        else -> null
    }
    val eylemGor by animateFloatAsState(if (ana && eylem != null && !Entry.busy) 1f else 0f, tween(300), label = "eylem")
    if (eylemGor > 0.01f && eylem != null) Box(Modifier.fillMaxWidth().offset(y = 616.dp), contentAlignment = Alignment.TopCenter) {
        Text(eylem.first, style = ts(17, 600, Color.White), modifier = Modifier.graphicsLayer { alpha = eylemGor; translationY = (1f - eylemGor) * 10.dp.toPx() }
            .height(52.dp).clip(RoundedCornerShape(26.dp)).background(eylem.second).clickable { eylem.third() }
            .wrapContentHeight(Alignment.CenterVertically).padding(horizontal = 26.dp))
    }

    AltMenu(ekran.tab, onceki) { i -> git(listOf(Ekran.Ana, Ekran.Degerler, Ekran.Gunluk, Ekran.Ytbs, Ekran.Ayarlar)[i]) }
}

/** Damla içindeki bir panel: kendi bölümünde belirir, diğerlerinde gizlenir (dokunulmaz). */
@Composable
private fun BoxScope.Panel(on: Boolean, w: Int, h: Int, content: @Composable BoxScope.() -> Unit) {
    val p by animateFloatAsState(if (on) 1f else 0f, if (on) tween(400, 180) else tween(150), label = "panel")
    if (p < 0.01f && !on) return
    Box(Modifier.align(Alignment.TopCenter).requiredSize(w.dp, h.dp).graphicsLayer {
        alpha = p; translationY = (1f - p) * 14.dp.toPx(); val s = 0.97f + 0.03f * p; scaleX = s; scaleY = s
    }, content = content)
}

@Composable
private fun Baslik(ekran: Ekran, durum: Durum, eksikler: List<String>, ana: Boolean) {
    val son = Entry.last
    val sonGiris = (son?.result as? Result.Saved)?.slot
    val gun = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.forLanguageTag("tr")))
    val (t, a) = when (ekran) {
        Ekran.Ana -> when (durum) {
            Durum.Calisiyor -> "Bot çalışıyor" to listOfNotNull(sonGiris?.let { "Son giriş $it" },
                when (eksikler.size) { 0 -> "eksik satır yok"; 1 -> "bir satır eksik"; else -> "${eksikler.size} satır eksik" }).joinToString(", ").replaceFirstChar { it.uppercase() }
            Durum.Duraklatildi -> "Bot duraklatıldı" to "Başlatana kadar giriş yapılmaz"
            Durum.Koptu -> "Laptopa ulaşılamıyor" to "Laptop açık mı, aynı Wi-Fi ağında mı?"
            Durum.Oturum -> "YTBS girişi gerekli" to "Oturum açılınca bot kaldığı yerden sürer"
        }
        Ekran.Kontrol -> "Bot kontrolü" to "Kapatınca damla yerine döner"
        Ekran.Giris -> "Bugünün değeri" to gun
        Ekran.Elle -> "Elle giriş" to "Değerleri laptoptan oku ya da kendin yaz" 
        Ekran.Degerler -> "Değerler" to "Günlük değer kağıdı, saatlik satırlar"
        Ekran.Gunluk -> "Günlük" to "Botun yaptığı işler, en yeni üstte"
        Ekran.Ytbs -> "YTBS" to "Oturum aç, gerisini bot yapar"
        Ekran.Ayarlar -> "Ayarlar" to "Bağlantı ve bot davranışı"
        Ekran.Kullanicilar, Ekran.Kisi -> "Ayarlar" to "YTBS kullanıcıları"
        Ekran.Guncelleme -> "Ayarlar" to "Güncellemeler"
        Ekran.Izinler -> "Ayarlar" to "İzinler"
    }
    // Süren uyarı (alarm) ana ekranda alt başlığın yerini alır
    val uyari = if (ana) Auto.warning.ifBlank { if (Auto.missed.isNotEmpty()) "Girilemedi: ${Auto.missed.joinToString()}. ${Auto.missedWhy}" else "" } else ""
    Row(Modifier.offset(64.dp, 40.dp).width(1152.dp), verticalAlignment = Alignment.Top) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(t, style = ts(36, 600, line = 42, spacing = (-0.02).em))
            Text(uyari.ifBlank { a }, style = ts(17, if (uyari.isBlank()) 400 else 500, if (uyari.isBlank()) Soluk else Turuncu, 24), maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 720.dp))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val l = Laptop.ok != false
            Cip(if (Laptop.ok == null) "Laptop bekleniyor" else if (l) "Laptop bağlı" else "Laptop koptu", l)
            val y = Page.ytbsOk != false && !Page.atLogin
            Cip(if (Page.ytbsOk == null) "YTBS açılıyor" else if (y) "YTBS açık" else "YTBS kapalı", y)
            if (ekran == Ekran.Ana) PingCip()
        }
    }
}

/** Ana ekranda 5 sn'de bir gecikme: internet (Google) ve YTBS. İlk ölçüme kadar "…", ulaşılamazsa "yok". */
@Composable
private fun PingCip() {
    var g by remember { mutableStateOf<Long?>(null) }
    var y by remember { mutableStateOf<Long?>(null) }
    var olculdu by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            coroutineScope {
                val a = async { com.lexi.ytbsbot.ytbs.Ping.measure(com.lexi.ytbsbot.ytbs.Ping.GOOGLE) }
                val b = async { com.lexi.ytbsbot.ytbs.Ping.measure(com.lexi.ytbsbot.ytbs.Ping.YTBS) }
                g = a.await(); y = b.await()
            }
            olculdu = true; kotlinx.coroutines.delay(5000)
        }
    }
    fun f(v: Long?) = if (!olculdu) "…" else v?.let { "$it ms" } ?: "yok"
    val gg = g; val yy = y
    Cip("İnternet ${f(gg)} · YTBS ${f(yy)}", !olculdu || (gg != null && yy != null && gg < 300 && yy < 300))
}

@Composable
private fun Cip(ad: String, iyi: Boolean) {
    Row(Modifier.height(48.dp).cam(24.dp).padding(start = 16.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(svg(if (iyi) Ik.iyi else Ik.kotu, 18f), null, tint = if (iyi) Petrol else Turuncu, modifier = Modifier.size(18.dp))
        Text(ad, style = ts(16, 500))
    }
}

/** Küçük cam yüzey (çip, alt menü). */
private fun Modifier.cam(r: Dp) = this.shadow(10.dp, RoundedCornerShape(r), ambientColor = Color(0x47123C44), spotColor = Color(0x47123C44))
    .clip(RoundedCornerShape(r))
    .background(Brush.linearGradient(listOf(Color.White.copy(alpha = 0.82f), Color.White.copy(alpha = 0.46f), Color.White.copy(alpha = 0.68f))))
    .border(1.dp, Color.White.copy(alpha = 0.7f), RoundedCornerShape(r))

@Composable
private fun YanDegerler(p: Float, ayar: Settings, dakika: LocalDateTime) {
    val sc = Auto.scan
    val last = Entry.last?.r
    val yg = sc?.yg ?: last?.yg; val og = sc?.og ?: last?.og; val mw = sc?.mw ?: last?.mw
    val sol = listOf(Triple("YG gerilimi", yg ?: "–", "kV"), Triple("OG gerilimi", og ?: "–", "kV"), Triple("Aktif güç", mw ?: "–", "MW"))
    val bugun = Sheets.load(Sheets.place(dakika).first)
    val hava = Sheet.HOURS.reversed().firstNotNullOfOrNull { bugun.row(it).sic.takeIf { s -> s.isNotBlank() } }
    val doluSay = if (Today.date == Today.place(dakika.minusMinutes(4)).first) Today.filled.size else null
    val sag = listOf(Triple("Kademe", ayar.kademe.ifBlank { "–" }, ""), Triple("Yağ sıcaklığı", ayar.yag.ifBlank { "–" }, "°C"),
        Triple("Hava, Nizip", hava ?: "–", "°C"), Triple("Bugünkü giriş", doluSay?.toString() ?: "–", "/ ${Today.due(dakika)}"))
    @Composable fun Kolon(x: Dp, liste: List<Triple<String, String, String>>, sagda: Boolean) {
        Column(Modifier.offset(x, 196.dp).width(240.dp).graphicsLayer { alpha = p; translationX = (1f - p) * (if (sagda) 48 else -48).dp.toPx() },
            verticalArrangement = Arrangement.spacedBy(28.dp), horizontalAlignment = if (sagda) Alignment.End else Alignment.Start) {
            liste.forEach { (ad, v, birim) ->
                Column(verticalArrangement = Arrangement.spacedBy(2.dp), horizontalAlignment = if (sagda) Alignment.End else Alignment.Start) {
                    Text(ad, style = ts(16, color = Soluk, line = 22))
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(v, style = ts(42, 300, line = 48, spacing = (-0.02).em))
                        if (birim.isNotBlank()) Text(" $birim", style = ts(18, color = Soluk, line = 34), modifier = Modifier.padding(bottom = 4.dp))
                    }
                }
            }
        }
    }
    Kolon(64.dp, sol, false)
    Kolon(976.dp, sag, true)
}

/** Günün 96 çeyreği: girilenler petrol, eksikler turuncu, gelecek gri. */
@Composable
private fun GunHalkasi(dakika: LocalDateTime) {
    val bilinir = Today.date == Today.place(dakika.minusMinutes(4)).first
    val due = Today.due(dakika)
    val dolu = Today.filled
    Canvas(Modifier.fillMaxSize()) {
        val c = Offset(size.width / 2, size.height / 2)
        val u = size.width / 440f
        for (i in 1..96) {
            val a = i / 96.0 * 2 * PI
            val ic = if (i % 4 == 0) 178f else 184f
            fun p(rr: Float) = Offset(c.x + (sin(a) * rr * u).toFloat(), c.y - (cos(a) * rr * u).toFloat())
            val name = Today.slotName(i)
            val (renk, kal) = when {
                i > due || !bilinir -> Gri to 2f
                name in dolu -> Petrol to 3.4f
                else -> TuruncuHalka to 6f
            }
            drawLine(renk, p(ic), p(196f), kal * u, StrokeCap.Round)
        }
    }
}

/** Damladaki su: sıradaki girişe yaklaştıkça yükselir, üstünde dalga kayar. */
@Composable
private fun BoxScope.Su(on: Boolean, saat: State<LocalDateTime>) {
    val t = rememberInfiniteTransition(label = "dalga")
    val kay by t.animateFloat(0f, 1f, infiniteRepeatable(tween(7000, easing = LinearEasing), RepeatMode.Restart), label = "kay")
    val now = saat.value
    val kalan = 900 - ((now.minute % 15) * 60 + now.second)
    val hedef = if (on) 26f + (1f - kalan / 900f) * 230f else 0f
    val yuk by animateFloatAsState(hedef, tween(500), label = "su")
    if (yuk < 1f) return
    Canvas(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height((yuk + 14).dp)) {
        val top = 14.dp.toPx()
        val wv = 300.dp.toPx()
        val path = Path().apply {
            val start = -kay * wv
            moveTo(start, top)
            var x = start
            while (x < size.width + wv) {
                quadraticTo(x + wv / 4, top - 10.dp.toPx(), x + wv / 2, top)
                quadraticTo(x + 3 * wv / 4, top + 10.dp.toPx(), x + wv, top)
                x += wv
            }
            lineTo(size.width + wv, size.height); lineTo(start, size.height); close()
        }
        drawPath(path, Brush.verticalGradient(listOf(Color(0xFFA8D8DC), Color(0xFF7FC3CA)), startY = 0f, endY = size.height))
    }
}

@Composable
private fun DamlaIci(durum: Durum, saat: State<LocalDateTime>, girildi: Boolean, eksikler: List<String>, ac: () -> Unit) {
    Box(Modifier.fillMaxSize().clip(CircleShape).clickable(onClick = ac), contentAlignment = Alignment.Center) {
        // Parıltı
        Canvas(Modifier.fillMaxSize()) {
            val u = size.width / 300f
            drawArc(Color.White.copy(alpha = 0.9f), 196f, 52f, false, topLeft = Offset(30 * u, 30 * u), size = androidx.compose.ui.geometry.Size(240 * u, 240 * u), style = Stroke(9 * u, cap = StrokeCap.Round))
        }
        val now = saat.value
        val kalan = 900 - ((now.minute % 15) * 60 + now.second)
        val sira = Values.slot(now.plusSeconds(kalan.toLong()))
        val busySlot = Values.slot(now)
        val (ust, orta, alt, boy) = when {
            Auto.filling -> listOf("${eksikler.firstOrNull() ?: ""} satırı", "Okunuyor", "Bir dakika sürmez", "46")
            Entry.busy -> listOf("$busySlot satırı", "Yazılıyor", "Bir dakika sürmez", "46")
            girildi -> listOf("${(Entry.last?.result as? Result.Saved)?.slot ?: ""} satırı", "Girildi", if (eksikler.isEmpty()) "Gün tamam" else "Kaydedildi", "46")
            durum == Durum.Calisiyor -> listOf("Sıradaki giriş", "%02d:%02d".format(kalan / 60, kalan % 60), "$sira satırı", "80")
            durum == Durum.Duraklatildi -> listOf("Bot", "Durdu", "Giriş yapılmıyor", "60")
            durum == Durum.Koptu -> listOf("Laptop", "Koptu", if (Laptop.lastOkAt.isNotBlank()) "Son okuma ${Laptop.lastOkAt}" else "Okuma yok", "60")
            else -> listOf("YTBS oturumu", "Kapandı", "Giriş bekleniyor", "54")
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ust, style = ts(17, 500, Koyu2, 24))
            Text(orta, style = ts(boy.toInt(), 300, line = 80, spacing = (-0.035).em), maxLines = 1)
            Text(alt, style = ts(17, 500, Koyu2, 24))
        }
    }
}

@Composable
private fun AltMenu(sira: Int, onceki: Int, sec: (Int) -> Unit) {
    val sekmeler = listOf(
        "Bot" to "M11 3C8 8 5 10.500 5 14a6 6 0 0 0 12 0c0-3.500-3-6-6-11z",
        "Değerler" to "M4 5h14M4 11h14M4 17h9",
        "Günlük" to "M11 4a7.500 7.500 0 1 0 0 15 7.500 7.500 0 0 0 0-15zM11 7.500V12l3 1.800",
        "YTBS" to "M11 3a8 8 0 1 0 0 16 8 8 0 0 0 0-16zM3 11h16M11 3c5 5 5 11 0 16M11 3c-5 5-5 11 0 16",
        "Ayarlar" to "M3 7h8M17 7h2M3 15h2M11 15h8M14 4.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5zM8 12.500a2.500 2.500 0 1 0 0 5 2.500 2.500 0 0 0 0-5z",
    )
    val saga = sira >= onceki
    val sol by animateDpAsState((8 + sira * 128).dp, spring(0.7f, if (saga) Spring.StiffnessLow else Spring.StiffnessMedium), label = "sol")
    val sagK by animateDpAsState((8 + (sira + 1) * 128).dp, spring(0.7f, if (saga) Spring.StiffnessMedium else Spring.StiffnessLow), label = "sag")
    Box(Modifier.offset(312.dp, 704.dp).size(656.dp, 72.dp).cam(36.dp)) {
        Box(Modifier.offset(sol, 8.dp).size(sagK - sol, 56.dp).clip(RoundedCornerShape(28.dp)).background(Petrol.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(28.dp)))
        Row(Modifier.fillMaxSize().padding(8.dp)) {
            sekmeler.forEachIndexed { i, (ad, d) ->
                val renk = if (i == sira) PetrolKoyu else Soluk
                Row(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(28.dp)).clickable { sec(i) },
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    Icon(svg(d, 22f, 2f), null, tint = renk, modifier = Modifier.size(22.dp))
                    Text(ad, style = ts(16, 600, renk), modifier = Modifier.padding(start = 8.dp))
                }
            }
        }
    }
}

// ——— Ortak parçalar ———

@Composable
private fun YuvarlakDugme(d: String, ad: String, size: Int = 48, bg: Color = Color.White.copy(alpha = 0.7f), tint: Color = Yazi, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.size(size.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(bg).clickable(enabled = enabled, onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(svg(d, 20f), ad, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun Hap(ad: String, ana: Boolean = false, h: Int = 56, size: Int = 17, renk: Color? = null, enabled: Boolean = true, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val bg = if (!enabled) Color(0x1F123C44) else if (ana) Petrol else Color.White.copy(alpha = 0.75f)
    Box(modifier.height(h.dp).clip(RoundedCornerShape((h / 2).dp)).background(bg).clickable(enabled = enabled, onClick = onClick).padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center) {
        Text(ad, style = ts(size, 600, renk ?: if (!enabled) Koyu2 else if (ana) Color.White else Yazi), maxLines = 1)
    }
}

@Composable
private fun PanelBasligi(ad: String, geri: () -> Unit, sag: @Composable RowScope.() -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        YuvarlakDugme(Ik.geri, "Geri", onClick = geri)
        Text(ad, style = ts(22, 600, line = 30), modifier = Modifier.weight(1f))
        sag()
    }
}

@Composable
private fun Anahtar(ad: String, alt: String, acik: Boolean, minH: Int = 74, onClick: () -> Unit) {
    val sol by animateDpAsState(if (acik) 28.dp else 4.dp, tween(if (acik) 420 else 220), label = "a")
    Row(Modifier.fillMaxWidth().heightIn(min = minH.dp).clip(RoundedCornerShape(30.dp)).background(Beyaz62).clickable(onClick = onClick).padding(horizontal = 22.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ad, style = ts(18, 500, line = 25)); Text(alt, style = ts(15, color = Soluk, line = 21))
        }
        Box(Modifier.size(58.dp, 34.dp).clip(RoundedCornerShape(17.dp)).background(if (acik) Petrol else Color(0xFF7B9195))) {
            Box(Modifier.offset(sol, 4.dp).size(26.dp).clip(CircleShape).background(Color.White))
        }
    }
}

@Composable
private fun Satir(ad: String, deger: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(Beyaz62).clickable(onClick = onClick).padding(start = 22.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(ad, style = ts(18, 500), modifier = Modifier.weight(1f))
        Text(deger, style = ts(16, color = Soluk))
        Icon(svg(Ik.ileri, 20f), null, tint = Yazi, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Kutu(etiket: String, deger: String, modifier: Modifier = Modifier, ipucu: String = "", sayi: Boolean = false, gizli: Boolean = false,
                 buyuk: Boolean = false, alt: String = "", onChange: (String) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(etiket, style = ts(15, color = Soluk, line = 20))
        BasicTextField(deger, onChange, singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = if (gizli) KeyboardType.Password else if (sayi) KeyboardType.Number else KeyboardType.Text, autoCorrectEnabled = false),
            visualTransformation = if (gizli) PasswordVisualTransformation() else VisualTransformation.None,
            textStyle = if (buyuk) ts(24, 500, spacing = 0.42.em) else ts(18), cursorBrush = SolidColor(Petrol),
            modifier = Modifier.fillMaxWidth().height(56.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.78f)),
            decorationBox = { inner ->
                Box(Modifier.fillMaxSize().padding(horizontal = 22.dp), contentAlignment = Alignment.CenterStart) {
                    if (deger.isEmpty() && ipucu.isNotEmpty()) Text(ipucu, style = ts(18, color = Gri))
                    inner()
                }
            })
        if (alt.isNotBlank()) Text(alt, style = ts(14, color = Soluk, line = 19))
    }
}

// ——— Paneller ———

@Composable
private fun KontrolPaneli(ayar: Settings, ayarla: (Settings) -> Unit, eksikler: List<String>, kapat: () -> Unit, kademe: () -> Unit, elle: () -> Unit) {
    val ctx = LocalContext.current
    val durdu = !Auto.running
    data class Karo(val ad: String, val alt: String, val d: String, val dolu: Boolean, val f: () -> Unit)
    val karolar = listOf(
        Karo(if (durdu) "Botu başlat" else "Duraklat", if (durdu) "Giriş yapılmıyor" else "Bot çalışıyor", if (durdu) "M9 5l13 9-13 9z" else "M10 6v16M18 6v16", !durdu) {
            if (durdu) Auto.start(ctx) else Auto.stop()
        },
        Karo("Eksiği tamamla", if (Auto.filling) "Giriliyor…" else eksikler.firstOrNull()?.let { "$it satırı boş" } ?: "Eksik satır yok",
            "M14 4C10 10 7 13 7 17a7 7 0 0 0 14 0c0-4-3-7-7-13zM11 17l2.300 2.300L17 15.500", false) { if (eksikler.isNotEmpty()) { Auto.fillMissing(ctx); kapat() } },
        Karo("Kademe ve yağ", "${ayar.kademe.ifBlank { "–" }}. kademe, ${ayar.yag.ifBlank { "–" }} °C",
            "M5 9h10M21 9h2M5 19h2M13 19h10M18 6a3 3 0 1 0 0 6 3 3 0 0 0 0-6zM10 16a3 3 0 1 0 0 6 3 3 0 0 0 0-6z", false, kademe),
        Karo("Test modu", if (ayar.testMode) "Açık, kayıt yapılmaz" else "Kapalı",
            "M11 4h6M12 4v8L6 22a1.500 1.500 0 0 0 1.300 2h13.400A1.500 1.500 0 0 0 22 22l-6-10V4M9 18h10", ayar.testMode) { ayarla(ayar.copy(testMode = !ayar.testMode)) },
    )
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Kontrol", style = ts(24, 600, line = 32), modifier = Modifier.weight(1f))
            Hap("Elle giriş", h = 48, size = 16, modifier = Modifier.padding(end = 10.dp), onClick = elle)
            YuvarlakDugme(Ik.x, "Kapat", onClick = kapat)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            karolar.chunked(2).forEach { sira ->
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    sira.forEach { k ->
                        val renk = if (k.dolu) Color.White else Yazi
                        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(30.dp)).background(if (k.dolu) Petrol else Beyaz62)
                            .clickable(onClick = k.f).padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Icon(svg(k.d, 28f), null, tint = renk, modifier = Modifier.size(28.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(k.ad, style = ts(19, 600, renk, 26)); Text(k.alt, style = ts(15, color = renk, line = 21))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KademeYag(ayar: Settings, kaydet: (Settings) -> Unit, vazgec: () -> Unit) {
    var kademe by remember { mutableIntStateOf(ayar.kademe.toIntOrNull() ?: 10) }
    var yag by remember { mutableIntStateOf(ayar.yag.toIntOrNull() ?: 30) }
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text("Kademe ve yağ", style = ts(24, 600, line = 32))
            Text("Günde bir kez gir, saatlik satırlarda gün boyu kullanılır.", style = ts(16, color = Soluk, line = 23), modifier = Modifier.padding(top = 4.dp))
        }
        listOf(Triple("Kademe", "$kademe", { d: Int -> kademe = (kademe + d).coerceIn(1, 40) }),
            Triple("Yağ sıcaklığı", "$yag °C", { d: Int -> yag = (yag + d).coerceIn(-20, 120) })).forEach { (ad, v, f) ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(40.dp)).background(Beyaz62).padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                YuvarlakDugme("M5 12h14", "$ad azalt", 64, Color.White, Petrol) { f(-1) }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(ad, style = ts(15, color = Soluk, line = 20)); Text(v, style = ts(38, 300, line = 44))
                }
                YuvarlakDugme("M12 5v14M5 12h14", "$ad artır", 64, Color.White, Petrol) { f(1) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Hap("Vazgeç", h = 60, size = 18, modifier = Modifier.weight(1f), onClick = vazgec)
            Hap("Kaydet", ana = true, h = 60, size = 18, modifier = Modifier.weight(1f)) { kaydet(ayar.copy(kademe = "$kademe", yag = "$yag")) }
        }
    }
}

/** Elle giriş: laptoptan oku ya da değerleri yaz, sonra o anki dilime gir (testte "Dene"). */
@Composable
private fun ElleGiris(ayar: Settings, geri: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var yg by remember { mutableStateOf(Auto.scan?.yg ?: "") }
    var og by remember { mutableStateOf(Auto.scan?.og ?: "") }
    var mw by remember { mutableStateOf(Auto.scan?.mw ?: "") }
    var okunuyor by remember { mutableStateOf(false) }
    var mesaj by remember { mutableStateOf("") }
    val sc = Auto.scan
    LaunchedEffect(sc) { sc?.let { s -> s.yg?.let { yg = it }; s.og?.let { og = it }; s.mw?.let { mw = it } } }
    val dilim by produceState(Values.slot(LocalDateTime.now())) { while (true) { value = Values.slot(LocalDateTime.now()); delay(5000) } }
    fun guven(v: String, c: Int?, okunan: String?) = if (c != null && v.isNotEmpty() && v == okunan) " · %$c" else ""
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PanelBasligi("Elle giriş", geri)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Kutu("YG kV" + guven(yg, sc?.ygC, sc?.yg), yg, Modifier.weight(1f), "161,28") { yg = it.replace('.', ',') }
            Kutu("OG kV" + guven(og, sc?.ogC, sc?.og), og, Modifier.weight(1f), "32,44") { og = it.replace('.', ',') }
            Kutu("MW" + guven(mw, sc?.mwC, sc?.mw), mw, Modifier.weight(1f), "7,9") { mw = it.replace('.', ',') }
        }
        Text(mesaj.ifBlank { "Okuma güveni %80'in altındaysa değeri SCADA ekranından kontrol et." }, style = ts(15, color = if (mesaj.isBlank()) Soluk else Koyu2, line = 21), maxLines = 3)
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Hap(if (okunuyor) "Okunuyor…" else "Laptoptan oku", enabled = !okunuyor, modifier = Modifier.weight(1f)) {
                scope.launch {
                    okunuyor = true
                    try {
                        var res = Auto.readOnce(ctx)
                        for (i in 1..2) { if (res.second == null) break; delay(1500); res = Auto.readOnce(ctx) }
                        mesaj = res.second?.let { "Okunamadı: $it" } ?: ""
                        if (res.second == null) res.first?.let { Entry.note("Okuma: YG ${it.yg} · OG ${it.og} · MW ${it.mw}", LogLine.Kind.OK) }
                        else Entry.note("Okunamadı: ${res.second}", LogLine.Kind.WARN)
                    } finally { okunuyor = false }
                }
            }
            Hap(if (Entry.busy) "Giriliyor…" else (if (ayar.testMode) "Dene $dilim" else "Gir $dilim"), ana = !ayar.testMode, enabled = !Entry.busy,
                renk = if (ayar.testMode && !Entry.busy) Color.White else null,
                modifier = Modifier.weight(1f).then(if (ayar.testMode && !Entry.busy) Modifier.clip(RoundedCornerShape(28.dp)).background(Color(0xFFD9822B)) else Modifier)) {
                val r = com.lexi.ytbsbot.ytbs.Reading(Values.normalize(yg) ?: yg.trim(), Values.normalize(og) ?: og.trim(), Values.normalize(mw) ?: mw.trim())
                val hata = Values.check(r)
                if (hata != null) { mesaj = "Girilmedi: $hata"; return@Hap }
                mesaj = ""
                scope.launch {
                    val s = Settings.load(ctx)
                    when (val res = Entry.run(r, s.kademe, s.yag, s.testMode)) {
                        is Result.Saved -> mesaj = "${res.slot} kaydedildi ve tabloda doğrulandı."
                        is Result.Tested -> mesaj = "Test: ${res.slot} kutuları dolduruldu, kaydedilmedi."
                        is Result.Failed -> mesaj = "Girilemedi: ${res.reason}"
                        Result.LoggedOut -> mesaj = "YTBS oturumu kapalı, önce giriş yap."
                    }
                }
            }
        }
    }
}

@Composable
private fun DegerlerPaneli() {
    val ctx = LocalContext.current
    val today = LocalDate.now()
    var gun by rememberSaveable { mutableStateOf(Sheets.place(LocalDateTime.now()).first.toString()) }
    val d = LocalDate.parse(gun)
    val v = Sheets.version
    val sheet = remember(gun, v) { Sheets.load(d) }
    LaunchedEffect(gun) { if (!d.isBefore(today.minusDays(1))) runCatching { Sheets.fillWeather(d, force = false) } }
    val ad = d.format(DateTimeFormatter.ofPattern("d MMMM EEEE", Locale.forLanguageTag("tr"))).split(" ").joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
    val liste = rememberLazyListState()
    LaunchedEffect(gun) { liste.scrollToItem((LocalDateTime.now().hour - 5).coerceIn(0, 18)) }
    Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            YuvarlakDugme(Ik.geri, "Önceki gün") { gun = d.minusDays(1).toString() }
            Text(ad, style = ts(20, 600, line = 28), textAlign = TextAlign.Center, modifier = Modifier.width(260.dp))
            YuvarlakDugme(Ik.ileri, "Sonraki gün", enabled = d.isBefore(today)) { gun = d.plusDays(1).toString() }
            Spacer(Modifier.weight(1f))
            Text(if (sheet.hava.isNotBlank()) "Hava ${sheet.hava.lowercase(Locale.forLanguageTag("tr"))} · ${sheet.filled} / 24 saat" else "${sheet.filled} / 24 saat",
                style = ts(16, color = Soluk), modifier = Modifier.padding(end = 16.dp))
            Hap("Değer kağıdını aç", ana = true, h = 48, size = 16) { degerKagidiPaylas(ctx, sheet) }
        }
        val basliklar = listOf("Saat", "YG (kV)", "OG (kV)", "MW", "Kademe", "Yağ (°C)", "Hava (°C)")
        var acik by remember(gun) { mutableStateOf<String?>(null) }
        var taslak by remember { mutableStateOf(com.lexi.ytbsbot.ytbs.SheetRow()) }
        fun sakla(n: Sheet) = Sheets.save(n)
        Column(Modifier.weight(1f)) {
            Row(Modifier.fillMaxWidth().height(44.dp).background(Color(0xFFEDF4F4)), verticalAlignment = Alignment.CenterVertically) {
                basliklar.forEachIndexed { i, t ->
                    Text(t, style = ts(15, 500, Soluk), textAlign = if (i == 0) TextAlign.Start else TextAlign.End, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                }
            }
            val simdi = Sheets.place(LocalDateTime.now())
            LazyColumn(state = liste, modifier = Modifier.fillMaxSize()) {
                items(Sheet.HOURS) { h ->
                    val x = sheet.row(h)
                    val on = acik == h
                    val bg = if (on) Petrol.copy(alpha = 0.08f) else if (simdi.first == d && simdi.second == h) Color.White.copy(alpha = 0.55f) else Color.Transparent
                    val hucre = listOf(x.yg, x.og, x.mw, x.kademe, x.yag, x.sic).map { it.ifBlank { "–" } }
                    Column {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1A123C44)))
                        Row(Modifier.fillMaxWidth().height(44.dp).background(bg).clickable { if (on) acik = null else { acik = h; taslak = x } }, verticalAlignment = Alignment.CenterVertically) {
                            Text(h, style = ts(18, 600), modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                            hucre.forEach { t -> Text(t, style = ts(18), textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(horizontal = 16.dp)) }
                        }
                        if (on) Column(Modifier.fillMaxWidth().background(Petrol.copy(alpha = 0.05f)).padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Kutu("YG kV", taslak.yg, Modifier.weight(1f)) { taslak = taslak.copy(yg = it) }
                                Kutu("OG kV", taslak.og, Modifier.weight(1f)) { taslak = taslak.copy(og = it) }
                                Kutu("MW", taslak.mw, Modifier.weight(1f)) { taslak = taslak.copy(mw = it) }
                                Kutu("Kademe", taslak.kademe, Modifier.weight(1f)) { taslak = taslak.copy(kademe = it) }
                                Kutu("Yağ °C", taslak.yag, Modifier.weight(1f)) { taslak = taslak.copy(yag = it) }
                                Kutu("Hava °C", taslak.sic, Modifier.weight(1f)) { taslak = taslak.copy(sic = it) }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Hap("$h kaydet", ana = true, h = 48, size = 16) {
                                    fun n(t: String) = Values.normalize(t) ?: t.trim()
                                    val t = taslak
                                    sakla(sheet.copy(rows = sheet.rows + (h to com.lexi.ytbsbot.ytbs.SheetRow(n(t.yg), n(t.og), n(t.mw), n(t.kademe), n(t.yag), n(t.sic)))))
                                    acik = null
                                }
                                Hap("Vazgeç", h = 48, size = 16) { acik = null }
                            }
                        }
                    }
                }
                // En yüksek / en düşük / ortalama
                item {
                    val rows = Sheet.HOURS.map { sheet.row(it) }
                    val cols = listOf(Sheets.stats(rows.map { it.yg }, 2), Sheets.stats(rows.map { it.og }, 2), Sheets.stats(rows.map { it.mw }, 1),
                        Sheets.stats(rows.map { it.kademe }, 0), Sheets.stats(rows.map { it.yag }, 0), Sheets.stats(rows.map { it.sic }, 0))
                    Column(Modifier.padding(top = 6.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color(0xFFEDF4F4))) {
                        listOf("En yüksek", "En düşük", "Ortalama").forEachIndexed { k, ad ->
                            Row(Modifier.fillMaxWidth().height(42.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(ad, style = ts(15, 600, PetrolKoyu), modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                                cols.forEachIndexed { c, t ->
                                    val v = listOf(t.first, t.second, t.third)[k]
                                    Text(if (k == 2 && c == 3) "–" else v.ifBlank { "–" }, style = ts(17, color = PetrolKoyu), textAlign = TextAlign.End, modifier = Modifier.weight(1f).padding(horizontal = 16.dp))
                                }
                            }
                        }
                    }
                }
                // Vardiya teslim
                item {
                    Column(Modifier.padding(top = 14.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Vardiya teslim", style = ts(15, 500, Soluk))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            listOf("00–08", "08–16", "16–24").forEachIndexed { k, ad ->
                                Kutu(ad, sheet.names[k], Modifier.weight(1f), "ad soyad") { t -> sakla(sheet.copy(names = sheet.names.toMutableList().also { it[k] = t })) }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Değer kağıdını Bara şablonuyla Excel olarak paylaşır. */
fun degerKagidiPaylas(ctx: android.content.Context, sheet: Sheet) {
    runCatching {
        val dir = java.io.File(ctx.cacheDir, "kagit").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = java.io.File(dir, "Değer Kağıdı ${sheet.day.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))}.xlsx")
        ctx.assets.open("deger-sablonu.xlsx").use { t -> f.outputStream().use { o -> com.lexi.ytbsbot.ytbs.SheetExcel.write(t, sheet, o) } }
        val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".paylas", f)
        val send = Intent(Intent.ACTION_SEND).setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
            .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(send, "Değer kağıdını paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }.onFailure { Toast.makeText(ctx, "Excel hazırlanamadı: ${it.message}", Toast.LENGTH_LONG).show() }
}

@Composable
private fun GunlukPaneli() {
    var suz by remember { mutableIntStateOf(0) }
    var once by remember { mutableIntStateOf(0) }
    var silSor by remember { mutableStateOf(false) }
    val turler = listOf("Tümü", "Başarılı", "Uyarı", "Hata", "Bilgi")
    fun tur(k: LogLine.Kind) = when (k) { LogLine.Kind.OK -> 1; LogLine.Kind.WARN -> 2; LogLine.Kind.ERROR -> 3; else -> 4 }
    val hepsi = Entry.log.toList().reversed()
    Column(Modifier.fillMaxSize().padding(start = 32.dp, end = 32.dp, top = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            val saga = suz >= once
            val sol by animateDpAsState((4 + suz * 140).dp, spring(0.7f, if (saga) Spring.StiffnessLow else Spring.StiffnessMedium), label = "s1")
            val sag by animateDpAsState((4 + (suz + 1) * 140).dp, spring(0.7f, if (saga) Spring.StiffnessMedium else Spring.StiffnessLow), label = "s2")
            Box(Modifier.size(708.dp, 56.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.55f))) {
                Box(Modifier.offset(sol, 4.dp).size(sag - sol, 48.dp).shadow(6.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(Color.White))
                Row(Modifier.fillMaxSize().padding(4.dp)) {
                    turler.forEachIndexed { i, t ->
                        val n = if (i == 0) hepsi.size else hepsi.count { tur(it.kind) == i }
                        Box(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).clickable { once = suz; suz = i }, contentAlignment = Alignment.Center) {
                            Text(androidx.compose.ui.text.buildAnnotatedString {
                                append("$t ")
                                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight(400))); append("$n"); pop()
                            }, style = ts(16, 600, if (i == suz) PetrolKoyu else Soluk))
                        }
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            if (silSor) {
                Text("Tümü silinsin mi?", style = ts(16, 500))
                Hap("Vazgeç", h = 48) { silSor = false }
                Hap("Temizle", h = 48, renk = Color.White, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Turuncu)) { Entry.clear(); silSor = false }
            } else if (hepsi.isNotEmpty()) Hap("Temizle", h = 48) { silSor = true }
        }
        val gor = hepsi.filter { suz == 0 || tur(it.kind) == suz }
        if (gor.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(if (hepsi.isEmpty()) "Günlük boş" else "Bu türde kayıt yok", style = ts(17, 600, line = 25))
                Text(if (hepsi.isEmpty()) "Bot bir iş yapınca burada görünür." else "Başka bir tür seçebilirsin.", style = ts(17, color = Soluk, line = 25))
            }
        } else LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
            val gunler = gor.groupBy { it.day }
            val bugun = LocalDate.now()
            gunler.forEach { (g, kayit) ->
                item(key = "g$g") {
                    val ld = runCatching { LocalDate.parse(g) }.getOrNull()
                    val adi = when (ld) {
                        bugun -> "Bugün, "; bugun.minusDays(1) -> "Dün, "; else -> ""
                    } + (ld?.format(DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("tr"))) ?: g)
                    Text(adi, style = ts(15, 500, Soluk, 22), modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 8.dp))
                }
                items(kayit) { x ->
                    val (d, renk, ad) = when (x.kind) {
                        LogLine.Kind.OK -> Triple(Ik.ok, Petrol, "Başarılı")
                        LogLine.Kind.WARN -> Triple(Ik.un, Turuncu, "Uyarı")
                        LogLine.Kind.ERROR -> Triple(Ik.x, Kirmizi, "Hata")
                        else -> Triple("M10 9v6M10 5.500v.1", Soluk, "Bilgi")
                    }
                    Column {
                        Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0x1A123C44)))
                        Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            Text(x.time.take(5), style = ts(18, 600), modifier = Modifier.width(62.dp))
                            Text(x.text, style = ts(18, line = 25), modifier = Modifier.weight(1f))
                            Row(Modifier.width(108.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (d.isNotEmpty()) Icon(svg(d, 20f), null, tint = renk, modifier = Modifier.size(18.dp))
                                Text(ad, style = ts(16, 500, renk))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun YtbsPaneli(yonet: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val kisiler = remember(Accounts.version) { Accounts.load(ctx) }
    var secili by rememberSaveable { mutableIntStateOf(0) }
    Row(Modifier.fillMaxSize().padding(32.dp), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
        Column(Modifier.width(300.dp).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Kim giriş yapıyor?", style = ts(20, 600, line = 28), modifier = Modifier.padding(bottom = 6.dp))
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (kisiler.isEmpty()) Text("Kayıtlı kullanıcı yok. Kullanıcıları yönet'ten ekle.", style = ts(16, color = Soluk, line = 23))
                kisiler.forEachIndexed { i, p ->
                    val sec = i == secili
                    Row(Modifier.fillMaxWidth().height(62.dp).clip(RoundedCornerShape(31.dp)).background(if (sec) Color.White else Color.White.copy(alpha = 0.4f))
                        .clickable { secili = i }.padding(start = 10.dp, end = 20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.size(42.dp).clip(CircleShape).background(if (sec) Petrol else Color(0x1A123C44)), contentAlignment = Alignment.Center) {
                            Text("${i + 1}", style = ts(17, 600, if (sec) Color.White else Yazi))
                        }
                        Text(p.name, style = ts(18, 500), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Hap("Kullanıcıları yönet", h = 52, modifier = Modifier.fillMaxWidth(), onClick = yonet)
            Hap("Bilgileri doldur", ana = true, h = 60, size = 18, enabled = kisiler.isNotEmpty(), modifier = Modifier.fillMaxWidth()) {
                val a = kisiler.getOrNull(secili) ?: return@Hap
                scope.launch {
                    val why = runCatching { Page.fillLogin(a.user, a.pass) }.getOrElse { it.message ?: "sayfa hazır değil" }
                    if (why == null) Entry.note("Giriş bilgileri dolduruldu: ${a.name}. Doğrulama kodunu girip Giriş'e bas.", LogLine.Kind.OK)
                    else { Entry.note("Giriş bilgileri doldurulamadı: $why", LogLine.Kind.WARN); Toast.makeText(ctx, "Doldurulamadı: $why", Toast.LENGTH_LONG).show() }
                }
            }
        }
        // Sağ kart: adres çubuğu; sayfanın kendisi sahnede bu kartın üstünde durur
        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(30.dp)).background(Color.White)) {
            Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 24.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("ytbs.teias.gov.tr", style = ts(16, color = Soluk), modifier = Modifier.weight(1f))
                YuvarlakDugme("M5 10h10", "Uzaklaştır", bg = Color.Transparent) { Page.zoomOut() }
                YuvarlakDugme("M10 5v10M5 10h10", "Yakınlaştır", bg = Color.Transparent) { Page.zoomIn() }
                YuvarlakDugme("M3 7V3h4M13 3h4v4M17 13v4h-4M7 17H3v-4", "Sayfayı sığdır", bg = Color.Transparent) { Page.fit() }
                YuvarlakDugme(Ik.don, "Sayfayı yenile", bg = Color.Transparent) { Page.retry() }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Zemin))
        }
    }
}

@Composable
private fun AyarlarPaneli(ayar: Settings, ayarla: (Settings) -> Unit, kademe: () -> Unit, kullanicilar: () -> Unit, guncelleme: () -> Unit, izinler: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sonuc by remember { mutableStateOf<Triple<String, Color, String>?>(null) } // simge, renk, yazı
    var mesgul by remember { mutableStateOf(false) }
    val izin = izinDurumu(ctx)
    val up = rememberUpdateState()
    Row(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("SCADA laptopu", style = ts(20, 600, line = 28))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Kutu("Laptop adresi", ayar.laptopHost, Modifier.weight(1f), "192.168.1.20") { ayarla(ayar.copy(laptopHost = it.replace(',', '.').trim())) }
                Hap(if (mesgul && sonuc?.third?.startsWith("Ağda") == true) "Arıyor" else "Bul", h = 56, renk = Petrol, enabled = !mesgul, modifier = Modifier.width(124.dp)) {
                    scope.launch {
                        mesgul = true; sonuc = Triple(Ik.don, Soluk, "Ağda laptop aranıyor")
                        val f = Laptop.find()
                        sonuc = if (f.isEmpty()) Triple(Ik.un, Turuncu, "Bulunamadı: program açık mı, aynı Wi-Fi'de mi?")
                        else { ayarla(Settings.load(ctx).copy(laptopHost = f[0].host)); Triple(Ik.ok, Petrol, "Laptop bulundu: ${f[0].host}") }
                        mesgul = false
                    }
                }
            }
            Kutu("Anahtar", ayar.laptopKey, Modifier.fillMaxWidth(), sayi = true, buyuk = true, alt = "Laptoptaki programda yazan 6 hane") {
                ayarla(ayar.copy(laptopKey = it.filter(Char::isDigit).take(6)))
            }
            Hap("Bağlantıyı dene", ana = true, h = 56, enabled = !mesgul, modifier = Modifier.fillMaxWidth()) {
                scope.launch {
                    mesgul = true
                    val s = Settings.load(ctx)
                    sonuc = when {
                        !Regex("""^\d{1,3}(\.\d{1,3}){3}(:\d+)?$""").matches(s.laptopHost) -> Triple(Ik.un, Turuncu, "Bağlanamadı: adres eksik ya da hatalı")
                        s.laptopKey.length < 6 -> Triple(Ik.un, Turuncu, "Bağlanamadı: anahtar 6 haneli olmalı")
                        else -> { sonuc = Triple(Ik.don, Soluk, "Bağlanıyor")
                            Laptop.check(s.laptopHost, s.laptopKey).fold({ Triple(Ik.ok, Petrol, "Bağlandı: $it") }, { Triple(Ik.un, Turuncu, "Bağlanamadı: ${it.message}") }) }
                    }
                    mesgul = false
                }
            }
            sonuc?.let { (d, renk, t) ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(RoundedCornerShape(28.dp)).background(Color.White.copy(alpha = 0.5f)).padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(svg(d, 20f), null, tint = renk, modifier = Modifier.size(20.dp)); Text(t, style = ts(16, 500, renk, 22))
                }
            }
            Spacer(Modifier.weight(1f))
            Text("Hava sıcaklığı Nizip konumundan kendiliğinden alınır.", style = ts(15, color = Soluk, line = 21), modifier = Modifier.padding(horizontal = 4.dp))
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Bot", style = ts(20, 600, line = 28), modifier = Modifier.padding(bottom = 4.dp))
            Anahtar("Test modu", "Değerleri yazar, kaydetmez", ayar.testMode, 66) { ayarla(ayar.copy(testMode = !ayar.testMode)) }
            Anahtar("Alarm sesi", "Giriş kaçınca ya da sorun sürünce çalar", ayar.alarm, 66) { ayarla(ayar.copy(alarm = !ayar.alarm)); if (ayar.alarm) Alarm.stop() }
            Anahtar("Ekran açık kalsın", "Tablet bu iş için ayrılmışsa", ayar.keepScreenOn, 66) {
                val n = ayar.copy(keepScreenOn = !ayar.keepScreenOn); ayarla(n)
                (ctx as? android.app.Activity)?.window?.let { w ->
                    if (n.keepScreenOn) w.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else w.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
            }
            Satir("YTBS kullanıcıları", "${remember(Accounts.version) { Accounts.load(ctx).size }} kişi", kullanicilar)
            Satir("Güncellemeler", (up as? UpdateState.Available)?.let { "${it.info.name} hazır" } ?: "Sürüm ${BuildConfig.VERSION_NAME}", guncelleme)
            Satir("İzinler", "${izin.count { it }} / 3 açık", izinler)
        }
    }
}

@Composable
private fun KullanicilarPaneli(geri: () -> Unit, duzenle: (Int?) -> Unit) {
    val ctx = LocalContext.current
    val kisiler = remember(Accounts.version) { Accounts.load(ctx) }
    var goster by remember { mutableIntStateOf(-1) }
    var silSor by remember { mutableIntStateOf(-1) }
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PanelBasligi("YTBS kullanıcıları", geri) { Hap("Kişi ekle", ana = true, h = 48) { duzenle(null) } }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (kisiler.isEmpty()) Text("Henüz kullanıcı yok. Kişi ekle ile başla.", style = ts(17, color = Soluk), modifier = Modifier.padding(16.dp))
            kisiler.forEachIndexed { i, p ->
                Row(Modifier.fillMaxWidth().height(78.dp).clip(RoundedCornerShape(39.dp)).background(Beyaz62).padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Box(Modifier.size(46.dp).clip(CircleShape).background(Petrol.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) { Text("${i + 1}", style = ts(17, 600, PetrolKoyu)) }
                    if (silSor == i) {
                        Text("${p.name} silinsin mi?", style = ts(18, 600), modifier = Modifier.weight(1f))
                        Hap("Vazgeç", h = 48, size = 16) { silSor = -1 }
                        Hap("Sil", h = 48, size = 16, renk = Color.White, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Turuncu)) {
                            Accounts.save(ctx, kisiler.filterIndexed { k, _ -> k != i }); silSor = -1
                        }
                    } else {
                        Text(p.name, style = ts(18, 600), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(210.dp))
                        Text(p.user, style = ts(18, color = Soluk), maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(210.dp))
                        Text(if (goster == i) p.pass else "••••••••", style = ts(18, color = Soluk), maxLines = 1, modifier = Modifier.weight(1f))
                        Text(if (goster == i) "Gizle" else "Göster", style = ts(16, 600, Petrol), textAlign = TextAlign.Center,
                            modifier = Modifier.width(88.dp).clip(RoundedCornerShape(24.dp)).clickable { goster = if (goster == i) -1 else i }.padding(vertical = 13.dp))
                        Hap("Düzenle", h = 48, size = 16, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White)) { duzenle(i) }
                        Hap("Sil", h = 48, size = 16, renk = Turuncu, modifier = Modifier.clip(RoundedCornerShape(24.dp)).background(Color.White)) { silSor = i }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            Icon(svg(Ik.kilit, 20f), null, tint = Soluk, modifier = Modifier.size(18.dp))
            Text("Şifreler yalnızca bu cihazda, şifreli saklanır.", style = ts(16, color = Soluk, line = 22), modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
private fun KisiPaneli(no: Int?, geri: () -> Unit) {
    val ctx = LocalContext.current
    val kisiler = remember(Accounts.version) { Accounts.load(ctx) }
    val eski = no?.let { kisiler.getOrNull(it) }
    var ad by remember(no) { mutableStateOf(eski?.name ?: "") }
    var kul by remember(no) { mutableStateOf(eski?.user ?: "") }
    var sifre by remember(no) { mutableStateOf(eski?.pass ?: "") }
    var acik by remember(no) { mutableStateOf(false) }
    val tamam = ad.isNotBlank() && kul.isNotBlank() && sifre.isNotEmpty()
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PanelBasligi(if (eski != null) "Kişiyi düzenle" else "Kişi ekle", geri)
        Kutu("Ad", ad, Modifier.fillMaxWidth()) { ad = it }
        Kutu("YTBS kullanıcı adı", kul, Modifier.fillMaxWidth()) { kul = it.trim() }
        Box {
            Kutu("Şifre", sifre, Modifier.fillMaxWidth(), gizli = !acik) { sifre = it.replace("\n", "") }
            Text(if (acik) "Gizle" else "Göster", style = ts(16, 600, Petrol), textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 6.dp, bottom = 4.dp).width(92.dp).clip(RoundedCornerShape(24.dp)).clickable { acik = !acik }.padding(vertical = 13.dp))
        }
        Spacer(Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Hap("Vazgeç", modifier = Modifier.weight(1f), onClick = geri)
            Hap("Kaydet", ana = true, enabled = tamam, modifier = Modifier.weight(1f)) {
                val a = Account(ad.trim(), kul.trim(), sifre)
                val liste = if (no == null || eski == null) kisiler + a else kisiler.mapIndexed { i, x -> if (i == no) a else x }
                if (Accounts.save(ctx, liste)) geri() else Toast.makeText(ctx, "Kaydedilemedi", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

@Composable
private fun GuncellemePaneli(geri: () -> Unit) {
    val ctx = LocalContext.current
    val u = rememberUpdateState()
    val info = when (u) { is UpdateState.Available -> u.info; is UpdateState.Downloading -> u.info; is UpdateState.Installing -> u.info; else -> null }
    val yuzde = (u as? UpdateState.Downloading)?.percent
    val yuklu = "Yüklü sürüm ${BuildConfig.VERSION_NAME}"
    val (durum, alt, simge, tint) = when (u) {
        is UpdateState.Downloading -> listOf("${info!!.name} indiriliyor", if (info.size > 0) "%.1f / %.1f MB".format(Locale.ROOT, info.size * u.percent / 100.0 / 1e6, info.size / 1e6).replace('.', ',') else yuklu, Ik.indir, Petrol)
        is UpdateState.Installing -> listOf("Kurulmaya hazır", "Android kurulum için onay ister", Ik.ok, Petrol)
        is UpdateState.Available -> listOf("Yeni sürüm var: ${u.info.name}", yuklu, Ik.indir, Petrol)
        UpdateState.Checking -> listOf("Denetleniyor", yuklu, Ik.don, Soluk)
        UpdateState.Failed -> listOf("Denetlenemedi", Updater.lastError.ifBlank { "bağlantı hatası" }, Ik.un, Turuncu)
        else -> listOf("Uygulama güncel", yuklu, Ik.ok, Petrol)
    }
    val notlar = (info?.notes ?: "").lines().map { it.trim().removePrefix("-").trim() }.filter { it.isNotBlank() }
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PanelBasligi("Güncellemeler", geri)
        Row(Modifier.padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.8f)), contentAlignment = Alignment.Center) {
                Icon(svg(simge as String, 20f), null, tint = tint as Color, modifier = Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f)) { Text(durum as String, style = ts(22, 600, line = 30)); Text(alt as String, style = ts(16, color = Koyu2, line = 23), maxLines = 2) }
            if (yuzde != null) Text("%$yuzde", style = ts(38, 300, line = 44))
        }
        Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(30.dp)).background(Color.White.copy(alpha = 0.6f)).padding(horizontal = 24.dp, vertical = 20.dp)
            .verticalScroll(rememberScrollState())) {
            Text(if (info != null) "${info.name} sürümündeki yenilikler" else "Yeni sürüm çıkınca yenilikleri burada görürsün", style = ts(17, 600, line = 25), modifier = Modifier.padding(bottom = 8.dp))
            notlar.forEach { n ->
                Row(Modifier.heightIn(min = 34.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(Petrol)); Text(n, style = ts(17, line = 25))
                }
            }
        }
        if (yuzde != null) Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = 0.75f))) {
            Box(Modifier.fillMaxWidth(yuzde / 100f).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Petrol))
        }
        val mesgul = u is UpdateState.Checking || u is UpdateState.Downloading || u is UpdateState.Installing
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Hap("Denetle", enabled = !mesgul, modifier = Modifier.weight(1f)) { Updater.check(force = true) }
            Hap(if (u is UpdateState.Installing) "Kuruluyor" else "Güncelle", ana = true, enabled = u is UpdateState.Available, modifier = Modifier.weight(1f)) { startUpdate(ctx) }
        }
    }
}

/** Bildirim, pil muafiyeti, güncelleme kurma izinleri açık mı. */
@Composable
private fun izinDurumu(ctx: android.content.Context): List<Boolean> {
    var tik by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(2000); tik++ } }
    return remember(tik) {
        listOf(
            runCatching { (ctx.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).areNotificationsEnabled() }.getOrDefault(false),
            runCatching { (ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(ctx.packageName) }.getOrDefault(false),
            runCatching { ctx.packageManager.canRequestPackageInstalls() }.getOrDefault(false),
        )
    }
}

@Composable
private fun IzinlerPaneli(geri: () -> Unit) {
    val ctx = LocalContext.current
    val izin = izinDurumu(ctx)
    fun ac(i: Intent) { runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    val satirlar = listOf(
        Triple("Bildirimler", "Hata ve uyarıları ekranda gösterir") { ac(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName)) },
        Triple("Pil tasarrufundan muaf", "Bot arka planda kapanmaz") {
            if (!izin[1]) ac(Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:${ctx.packageName}")))
            else ac(Intent(SysSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        },
        Triple("Güncelleme kurma", "Yeni sürümü uygulama içinden kurar") { ac(Intent(SysSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${ctx.packageName}"))) },
    )
    Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PanelBasligi("İzinler", geri)
        satirlar.forEachIndexed { i, (ad, alt, f) -> Anahtar(ad, alt, izin[i], 84, f) }
        Spacer(Modifier.weight(1f))
        Text("Anahtara dokununca Android kendi izin ekranını açar.", style = ts(15, color = Soluk, line = 21), textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}
