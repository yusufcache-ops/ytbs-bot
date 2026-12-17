package com.lexi.ytbsbot.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import com.lexi.ytbsbot.ytbs.Entry
import com.lexi.ytbsbot.ytbs.Auto
import com.lexi.ytbsbot.ytbs.Alarm
import com.lexi.ytbsbot.ocr.Capture
import com.lexi.ytbsbot.ocr.Reader
import com.lexi.ytbsbot.ytbs.LogLine
import com.lexi.ytbsbot.ytbs.Page as YtbsPage
import com.lexi.ytbsbot.ytbs.Reading
import com.lexi.ytbsbot.ytbs.Values
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import android.net.Uri
import android.provider.Settings as SysSettings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import com.lexi.ytbsbot.BuildConfig
import com.lexi.ytbsbot.data.Settings
import com.lexi.ytbsbot.update.UpdateState
import com.lexi.ytbsbot.update.Updater

/** Güncelleme durumunu dinler. */
@Composable
fun rememberUpdateState(): UpdateState {
    var s by remember { mutableStateOf(Updater.state) }
    DisposableEffect(Unit) {
        val l: (UpdateState) -> Unit = { s = it }
        Updater.listeners += l
        onDispose { Updater.listeners -= l }
    }
    return s
}

/** Kurulum izni yoksa ayara götürür; varsa indirip kurar. */
fun startUpdate(ctx: android.content.Context) {
    if (!ctx.packageManager.canRequestPackageInstalls()) {
        Toast.makeText(ctx, "Güncellemeyi kurmak için YTBS Bot'a izin ver, sonra tekrar dene.", Toast.LENGTH_LONG).show()
        ctx.startActivity(Intent(SysSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
        return
    }
    Updater.install(ctx)
}

/** Yeni sürüm bulununca bir kez "Yenilikler" penceresi; indirme ilerlemesi pencerede görünür. */
@Composable
fun UpdatePrompt() {
    val ctx = LocalContext.current
    val u = rememberUpdateState()
    var dismissed by rememberSaveable { mutableStateOf(-1) }
    val info = when (u) {
        is UpdateState.Available -> u.info
        is UpdateState.Downloading -> u.info
        is UpdateState.Installing -> u.info
        else -> null
    } ?: return
    if (dismissed == info.code && u is UpdateState.Available) return
    val c = Lg.c
    GlassDialog({ dismissed = info.code }) {
        Text("Yeni sürüm: ${info.name}", style = LgType.window, color = c.ink)
        Text(info.notes.ifBlank { "Bu sürüm için not yazılmamış." }, style = LgType.body, color = c.inkMuted)
        when (u) {
            is UpdateState.Downloading -> Progress("İndiriliyor · %${u.percent}", u.percent / 100f)
            is UpdateState.Installing -> Progress("Kuruluyor…", 1f)
            else -> {
                LgButton("Güncelle", { startUpdate(ctx) }, kind = BtnKind.PRIMARY)
                LgButton("Sonra", { dismissed = info.code }, kind = BtnKind.GHOST)
            }
        }
    }
}

@Composable
private fun Progress(label: String, value: Float) {
    val c = Lg.c
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = LgType.numSm, color = c.inkMuted)
        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(999.dp)).background(c.glassFillStrong)) {
            Box(Modifier.fillMaxWidth(value.coerceIn(0f, 1f)).height(8.dp).clip(RoundedCornerShape(999.dp)).background(c.brand))
        }
    }
}

/** Durum rozeti: hap, renkli nokta; çalışırken nokta nabız gibi atar. */
@Composable
private fun StatusBadge(busy: Boolean) {
    val c = Lg.c
    val q = when {
        Auto.sessionLost -> Quad(c.danger.copy(alpha = 0.12f), c.dangerText, c.danger, "Oturum düştü")
        Auto.missed.isNotEmpty() -> Quad(c.danger.copy(alpha = 0.12f), c.dangerText, c.danger, "Hata")
        busy -> Quad(c.identity.copy(alpha = 0.14f), c.identityText, c.identity, "Giriliyor")
        Auto.running -> Quad(c.identity.copy(alpha = 0.14f), c.identityText, c.identity, "Çalışıyor")
        else -> Quad(Color(0xFF5A6785).copy(alpha = 0.12f), c.inkMuted, c.idle, "Duraklatıldı")
    }
    val pulse = Auto.running || busy
    val t = if (pulse) androidx.compose.animation.core.rememberInfiniteTransition(label = "nabız").animateFloat(0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween(1800, easing = androidx.compose.animation.core.LinearOutSlowInEasing)), label = "nabız").value else 0f
    Row(Modifier.height(22.dp).clip(RoundedCornerShape(999.dp)).background(q.a).padding(start = 8.dp, end = 9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).drawBehind {
            if (pulse) drawCircle(q.c.copy(alpha = 0.55f * (1f - t)), radius = size.minDimension / 2 + 7.dp.toPx() * t)
            drawCircle(q.c)
        })
        Spacer(Modifier.width(6.dp))
        Text(q.d, style = LgType.caption, color = q.b, maxLines = 1)
    }
}

/** Başlıktaki Başlat / Durdur butonu. */
@Composable
private fun StartStop(running: Boolean, onClick: () -> Unit) {
    val c = Lg.c
    val shape = RoundedCornerShape(12.dp)
    val fg = if (running) c.dangerText else Color.White
    Row((if (running) Modifier.clip(shape).background(c.danger.copy(alpha = 0.08f)).border(1.dp, c.danger.copy(alpha = 0.18f), shape)
        else Modifier.shadow(6.dp, shape, ambientColor = c.brand.copy(alpha = 0.7f), spotColor = c.brand.copy(alpha = 0.7f)).clip(shape).background(c.brand))
        .clickable(onClick = onClick).height(40.dp).padding(start = 12.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(if (running) LgIcons.Stop else LgIcons.Play, null, tint = fg, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (running) "Durdur" else "Başlat", style = LgType.section, color = fg, maxLines = 1)
    }
}

/** Okunan değer kartı: ad, güven noktası, büyük sayı ve birim. Çalışmıyorken gri nokta ve okuma saati. */
@Composable
private fun ValueCard(name: String, value: String?, unit: String, conf: Int?, read: Boolean, wide: Boolean, modifier: Modifier) {
    val c = Lg.c
    val live = Auto.running
    val dot = when {
        !read -> Color(0xFFA3ABBD)
        value == null -> c.danger
        !live -> Color(0xFFA3ABBD)
        conf == null || conf >= 90 -> c.success
        conf >= 80 -> c.warning
        else -> c.danger
    }
    val note = when {
        !read -> ""
        live && conf != null && value != null -> "%$conf"
        else -> Auto.scanAt
    }
    Column(modifier.glass(c, RoundedCornerShape(16.dp)).padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = LgType.caption, color = c.inkMuted, modifier = Modifier.weight(1f))
            Box(Modifier.size(8.dp).drawBehind { drawCircle(dot.copy(alpha = 0.2f), radius = size.minDimension / 2 + 2.dp.toPx()); drawCircle(dot) })
            if (note.isNotEmpty()) Text(note, style = LgType.numSm.copy(fontSize = 11.sp), color = c.inkFaint, maxLines = 1, modifier = Modifier.padding(start = 5.dp))
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value ?: "—", style = LgType.numLg.copy(fontSize = if (wide) 24.sp else 20.sp, lineHeight = if (wide) 28.sp else 24.sp, letterSpacing = (-0.03).em),
                color = if (read && value == null) c.dangerText else if (live || !read) c.ink else c.inkMuted, maxLines = 1, softWrap = false)
            Spacer(Modifier.width(4.dp))
            Text(unit, style = LgType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = c.inkFaint, modifier = Modifier.padding(bottom = 2.dp))
        }
    }
}

private data class Quad(val a: Color, val b: Color, val c: Color, val d: String)

/** Başlıktaki uygulama karosu: mavi → turkuaz gradyan, beyaz glif. */
@Composable
private fun AppTile(size: Int) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp))
        .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(Color(0xFF2F6BF0), Color(0xFF12C2D8)))),
        contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Image(androidx.compose.ui.res.painterResource(com.lexi.ytbsbot.R.drawable.ic_glyph), null,
            Modifier.size((size * 0.72f).dp))
    }
}

/** Kare ikon butonu (40 dp). */
@Composable
private fun IconBtn(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.5f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(icon, label, tint = Color(0xFF34405C), modifier = Modifier.size(20.dp))
    }
}

/** Ana ekran: üstte test şeridi ve bot paneli, altta canlı YTBS sayfası. */
@Composable
fun BotScreen(onSettings: () -> Unit, onLog: () -> Unit) {
    val c = Lg.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var s by remember { mutableStateOf(Settings.load(ctx)) }
    var yg by rememberSaveable { mutableStateOf("") }
    var og by rememberSaveable { mutableStateOf("") }
    var mw by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { s = Settings.load(ctx) }
    var reading by remember { mutableStateOf(false) }
    var startAfter by remember { mutableStateOf(false) }
    val askCapture = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val data = res.data
        if (res.resultCode == Activity.RESULT_OK && data != null) { Capture.start(ctx, data); if (startAfter) Auto.start(ctx) }
        else Entry.note("Ekran okuma izni verilmedi.", LogLine.Kind.WARN)
        startAfter = false
    }
    // Geri sayım için saniyede bir yenile
    var now by remember { mutableStateOf(java.time.LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { now = java.time.LocalDateTime.now(); delay(1000) } }

    fun enter() {
        val r = Reading(Values.normalize(yg) ?: "", Values.normalize(og) ?: "", Values.normalize(mw) ?: "")
        val err = Values.check(r)
        if (err != null) { Entry.note("Giriş yapılmadı: $err", LogLine.Kind.ERROR); return }
        val now = java.time.LocalDateTime.now()
        if (now.minute / 15 == 0 && !s.testMode && (s.kademe.isBlank() || s.yag.isBlank()))
            Entry.note("Saat başı: kademe/yağ boş, Ayarlar'dan gir (boş bırakılacak).", LogLine.Kind.WARN)
        scope.launch { Entry.run(r, s.kademe, s.yag, s.testMode, now) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        // Test modu şeridi: panel daraltılmış olsa da görünür
        if (s.testMode) Row(Modifier.fillMaxWidth().background(c.testStrip).padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(LgIcons.Flask, null, tint = c.testStripText, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(8.dp))
            Text("Test modu açık", style = LgType.caption, color = c.testStripText)
            Text(" · Kutular doldurulur, + basılmaz", style = LgType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                color = c.testStripText, maxLines = 1)
        }

        val slot = Values.slot(now)
        val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 520 // tablet
        val passed = (now.minute % 15) * 60 + now.second
        val left = 900 - passed
        val nextAt = now.plusSeconds(left.toLong())
        val next = Values.slot(nextAt)
        val kalan = "${left / 60}:${"%02d".format(left % 60)}"
        val scan = Auto.scan
        val trouble = Auto.sessionLost || Auto.missed.isNotEmpty()

        fun startStop() {
            if (Auto.running) Auto.stop()
            else if (Capture.active) Auto.start(ctx)
            else { startAfter = true; askCapture.launch((ctx.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent()) }
        }
        fun readScreen() {
            if (!Capture.active) { askCapture.launch((ctx.getSystemService(android.content.Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager).createScreenCaptureIntent()); return }
            scope.launch {
                reading = true
                try {
                    val bmp = Capture.frame()
                    if (bmp == null) { Entry.note("Ekran görüntüsü henüz gelmedi, tekrar dene.", LogLine.Kind.WARN); return@launch }
                    // Tutmazsa kısa arayla iki kez daha dener (ekran o an yenileniyor olabilir)
                    var r = Reader.read(bmp)
                    for (i in 1..2) { if (r.complete) break; delay(1500); r = Reader.read(Capture.frame() ?: break) }
                    Auto.seen(r)
                    r.yg?.let { yg = it }; r.og?.let { og = it }; r.mw?.let { mw = it }
                    if (r.complete) Entry.note("Okuma: YG ${r.yg} · OG ${r.og} · MW ${r.mw}", LogLine.Kind.OK)
                    else Entry.note("Okunamadı: ${r.missing} · ${r.seen.take(160)} · kare ${bmp.width}x${bmp.height}", LogLine.Kind.WARN)
                } finally { reading = false }
            }
        }

        if (open) Column(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Başlık: ikon, ad, durum, Günlük, Ayarlar, Başlat / Durdur
            Row(Modifier.fillMaxWidth().glass(c, RoundedCornerShape(20.dp)).padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (wide) 10.dp else 8.dp)) {
                AppTile(36)
                Column(Modifier.weight(1f)) {
                    Text("YTBS Bot", style = LgType.heading.copy(fontSize = 16.sp, lineHeight = 20.sp), color = c.ink, maxLines = 1)
                    Row(Modifier.padding(top = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        StatusBadge(Entry.busy)
                        if (wide) {
                            Spacer(Modifier.width(8.dp))
                            Text("Nizip OSB Mobil TM", style = LgType.bodySm.copy(fontSize = 12.sp), color = c.inkFaint, maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    }
                }
                IconBtn(LgIcons.ListIcon, "Günlük", onLog)
                IconBtn(LgIcons.Settings, "Ayarlar", onSettings)
                StartStop(Auto.running) { startStop() }
            }

            // Oturum düştü uyarısı
            if (Auto.sessionLost) Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp))
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color(0xFFFFECEE).copy(alpha = 0.92f), Color(0xFFFFF6F7).copy(alpha = 0.86f))))
                .border(1.dp, c.danger.copy(alpha = 0.28f), RoundedCornerShape(20.dp)).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(c.danger), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(LgIcons.Alert, null, tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("YTBS oturumu düştü.", style = LgType.heading.copy(fontSize = 17.sp, lineHeight = 22.sp), color = Color(0xFF8E1A28))
                        Text("Aşağıdaki sayfadan giriş yap. Giriş yapınca bot kaldığı yerden devam eder.", style = LgType.body.copy(fontSize = 14.sp), color = Color(0xFF5B2430))
                    }
                }
                if (Alarm.ringing) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Alarmı sustur", style = LgType.section, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(14.dp)).background(c.danger).clickable { Alarm.stop() }.padding(horizontal = 16.dp, vertical = 12.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Alarm çalıyor", style = LgType.numSm, color = Color(0xFF8E1A28))
                }
            }
            // Girilemeyen saat uyarısı (okuma tutmadı ya da giriş yapılamadı)
            if (!Auto.sessionLost && Auto.missed.isNotEmpty()) Column(Modifier.fillMaxWidth().glass(c, RoundedCornerShape(20.dp))
                .border(1.dp, c.danger.copy(alpha = 0.3f), RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(c.danger.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(LgIcons.Close, null, tint = c.dangerText, modifier = Modifier.size(20.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${Auto.missed.joinToString(", ")} girişi yapılmadı", style = LgType.label, color = Color(0xFF8E1A28))
                        Text("${Auto.missedWhy} Bu saati elle girmen gerekiyor.", style = LgType.bodySm, color = c.inkMuted)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (Alarm.ringing) Text("Alarmı sustur", style = LgType.section, color = Color.White,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.danger).clickable { Alarm.stop() }.padding(horizontal = 14.dp, vertical = 10.dp))
                    Text("Tamam", style = LgType.section, color = c.brandText,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.brand.copy(alpha = 0.08f)).clickable { Auto.dismissMissed() }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }

            // Sıradaki giriş: halka ve geri sayım (uyarı varken yerini uyarı kartı alır)
            if (!trouble) Row(Modifier.fillMaxWidth().glass(c, RoundedCornerShape(20.dp)).padding(start = 12.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                val ring = if (Auto.running) c.identity else Color(0xFFA3ABBD)
                Box(Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                        val w = 5.dp.toPx()
                        val st = androidx.compose.ui.graphics.drawscope.Stroke(w, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                        val tl = androidx.compose.ui.geometry.Offset(w / 2, w / 2)
                        val sz = androidx.compose.ui.geometry.Size(size.width - w, size.height - w)
                        drawArc(Color(0xFF0E1A33).copy(alpha = 0.08f), 0f, 360f, false, tl, sz, style = st)
                        if (Auto.running) drawArc(ring, -90f, 360f * passed / 900f, false, tl, sz, style = st)
                    }
                    androidx.compose.material3.Icon(LgIcons.Clock, null, tint = ring, modifier = Modifier.size(20.dp))
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text("Sıradaki giriş", style = LgType.caption, color = c.inkFaint)
                    Text(androidx.compose.ui.text.buildAnnotatedString {
                        append(next)
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = c.idle)); append(" · "); pop()
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = if (Auto.running) c.identityText else c.inkFaint))
                        append(if (Auto.running) "$kalan kaldı" else "beklemede"); pop()
                    }, style = LgType.numLg.copy(fontSize = if (wide) 26.sp else 22.sp, lineHeight = if (wide) 32.sp else 28.sp, letterSpacing = (-0.02).em),
                        color = c.ink, maxLines = 1, softWrap = false)
                    val hour = if (nextAt.minute == 0) nextAt else nextAt.plusHours(1).withMinute(0)
                    Text(if (Auto.running) "Saat başı ${Values.slot(hour)} · kademe ve yağ da girilecek" else "Başlat ile sıradaki dilimden devam eder",
                        style = LgType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = c.inkFaint, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                }
            }

            // Okunan değerler ve okuma güveni
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ValueCard("YG", scan?.yg, "kV", scan?.ygC, scan != null, wide, Modifier.weight(1f))
                ValueCard("OG", scan?.og, "kV", scan?.ogC, scan != null, wide, Modifier.weight(1f))
                ValueCard("MW", scan?.mw, "MW", scan?.mwC, scan != null, wide, Modifier.weight(1f))
            }

            // Son giriş
            val last = Entry.last
            if (last != null) Row(Modifier.fillMaxWidth().glass(c, RoundedCornerShape(14.dp)).padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val (a, b, col) = when (val r = last.result) {
                    is com.lexi.ytbsbot.ytbs.Result.Saved -> Triple("kaydedildi", "tabloda doğrulandı", c.success)
                    is com.lexi.ytbsbot.ytbs.Result.Tested -> Triple("dolduruldu", "+ basılmadı (test)", c.warning)
                    is com.lexi.ytbsbot.ytbs.Result.Failed -> Triple("yapılamadı", r.reason, c.danger)
                    com.lexi.ytbsbot.ytbs.Result.LoggedOut -> Triple("yapılamadı", "oturum kapalı", c.danger)
                }
                val text = when (col) { c.success -> c.successText; c.warning -> c.warningText; else -> c.dangerText }
                Box(Modifier.size(22.dp).clip(RoundedCornerShape(999.dp)).background(col.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(if (col == c.success) LgIcons.Check else LgIcons.Alert, null, tint = text, modifier = Modifier.size(14.dp))
                }
                Spacer(Modifier.width(10.dp))
                Text(androidx.compose.ui.text.buildAnnotatedString {
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = c.inkFaint)); append("Son giriş "); pop()
                    pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = JetBrainsMono)); append(last.slot); pop()
                    append(" $a")
                    pushStyle(androidx.compose.ui.text.SpanStyle(color = text)); append(" · $b"); pop()
                }, style = LgType.bodySm, color = c.ink, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }

            // Elle giriş, ekrandan okuma ve test modu
            Column(Modifier.fillMaxWidth().glass(c, RoundedCornerShape(20.dp)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Num("YG kV", yg, "161,28", Modifier.weight(1f)) { yg = it }
                    Num("OG kV", og, "32,44", Modifier.weight(1f)) { og = it }
                    Num("MW", mw, "7,9", Modifier.weight(1f)) { mw = it }
                    LgButton(if (Entry.busy) "Giriliyor…" else if (s.testMode) "Test et $slot" else "Şimdi gir $slot",
                        { enter() }, Modifier.weight(1.4f), kind = BtnKind.PRIMARY, enabled = !Entry.busy)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (!Capture.active) "Ekran okumayı başlat" else if (reading) "Okunuyor…" else "Ekrandan oku", style = LgType.section, color = c.brandText,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.brand.copy(alpha = 0.08f)).clickable(enabled = !reading) { readScreen() }
                            .padding(horizontal = 14.dp, vertical = 10.dp))
                    if (Capture.active && !Auto.running) Text("Okumayı kapat", style = LgType.section, color = c.inkMuted,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { Capture.stop(ctx) }.padding(horizontal = 10.dp, vertical = 10.dp))
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Test modu", style = LgType.section, color = c.ink)
                        Text("Açıkken kutular doldurulur, + basılmaz", style = LgType.caption.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = c.inkFaint)
                    }
                    LgToggle(s.testMode, onColor = c.warning) { s = s.copy(testMode = !s.testMode).also { it.save(ctx) } }
                }
            }
        } else Row(Modifier.padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 4.dp).fillMaxWidth().height(52.dp)
            .glass(c, RoundedCornerShape(18.dp)).padding(start = 10.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            // Daraltılmış panel
            AppTile(30)
            Spacer(Modifier.width(10.dp))
            StatusBadge(Entry.busy)
            Spacer(Modifier.width(10.dp))
            Text(if (Auto.running) "$next · $kalan" else next, style = LgType.version, color = c.ink, maxLines = 1)
            Text(if (scan != null) listOf(scan.yg, scan.og, scan.mw).joinToString(" · ") { it ?: "—" } else "", style = LgType.numSm, color = c.inkMuted, maxLines = 1,
                textAlign = TextAlign.End, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 8.dp))
            IconBtn(LgIcons.ChevronDown, "Paneli genişlet") { open = true }
        }

        // Daralt / genişlet tutamacı
        Box(Modifier.fillMaxWidth().height(24.dp).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { open = !open },
            contentAlignment = Alignment.Center) {
            Box(Modifier.width(40.dp).height(5.dp).clip(RoundedCornerShape(999.dp)).background(Color(0xFFB9C1D2)))
            Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(1.dp).background(Color(0xFF0E1A33).copy(alpha = 0.1f)))
        }

        // Canlı YTBS sayfası
        Column(Modifier.weight(1f).fillMaxWidth().background(Color.White)) {
            Row(Modifier.fillMaxWidth().height(36.dp).background(Color(0xFFF6F7FA)).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Icon(LgIcons.Lock, null, tint = c.inkMuted, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(8.dp))
                Text("ytbs.teias.gov.tr", style = LgType.numSm, color = c.inkMuted, modifier = Modifier.weight(1f), maxLines = 1)
                Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable { YtbsPage.view(ctx).loadUrl(YtbsPage.HOME) },
                    contentAlignment = Alignment.Center) {
                    androidx.compose.material3.Icon(LgIcons.Refresh, "Sayfayı yenile", tint = c.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Color(0xFFE4E8EF)))
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { context -> YtbsPage.view(context).also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
            )
        }
    }
}

/** Değer alanı: küçük etiket, 42 dp beyaz kutu, JetBrains Mono. */
@Composable
private fun Num(label: String, value: String, hint: String, modifier: Modifier, onChange: (String) -> Unit) {
    val c = Lg.c
    val shape = RoundedCornerShape(12.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(label, style = LgType.caption.copy(fontSize = 11.sp), color = c.inkMuted)
        androidx.compose.foundation.text.BasicTextField(
            value, { v -> onChange(v.filter { it.isDigit() || it == ',' || it == '.' }) }, singleLine = true,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
            textStyle = LgType.version.copy(fontSize = 15.sp, color = c.ink),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(c.brand),
            modifier = Modifier.fillMaxWidth().height(42.dp).clip(shape).background(Color.White.copy(alpha = 0.85f))
                .border(1.dp, Color(0xFF0E1A33).copy(alpha = 0.12f), shape),
            decorationBox = { inner ->
                Box(Modifier.fillMaxSize().padding(horizontal = 10.dp), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, style = LgType.version.copy(fontSize = 15.sp), color = c.inkFaint.copy(alpha = 0.6f), maxLines = 1, softWrap = false)
                    inner()
                }
            },
        )
    }
}

@Composable
private fun kindColor(k: LogLine.Kind): Color = when (k) {
    LogLine.Kind.OK -> Lg.c.success; LogLine.Kind.WARN -> Lg.c.warning; LogLine.Kind.ERROR -> Lg.c.danger; LogLine.Kind.INFO -> Lg.c.brand
}

@Composable
private fun kindText(k: LogLine.Kind): Color = when (k) {
    LogLine.Kind.OK -> Lg.c.successText; LogLine.Kind.WARN -> Lg.c.warningText; LogLine.Kind.ERROR -> Lg.c.dangerText; LogLine.Kind.INFO -> Lg.c.brandText
}

private fun kindName(k: LogLine.Kind) = when (k) {
    LogLine.Kind.OK -> "Başarılı"; LogLine.Kind.WARN -> "Uyarı"; LogLine.Kind.ERROR -> "Hata"; LogLine.Kind.INFO -> "Bilgi"
}

/** Alt ekran başlığı: geri, başlık, sağda isteğe bağlı eylem. */
@Composable
private fun SubPage(title: String, onBack: () -> Unit, action: (@Composable () -> Unit)? = null, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    val c = Lg.c
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(LgIcons.Back, "Geri", onBack)
            Spacer(Modifier.width(10.dp))
            Text(title, style = LgType.window.copy(fontSize = 24.sp, lineHeight = 30.sp), color = c.ink, modifier = Modifier.weight(1f))
            action?.invoke()
        }
        content()
    }
}

/** Ayar grubu: başlık ve 22 dp köşeli cam kart. */
@Composable
private fun Group(title: String, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Text(title, style = LgType.section.copy(fontSize = 13.sp), color = Lg.c.inkMuted, modifier = Modifier.padding(start = 18.dp, top = 16.dp, bottom = 10.dp))
    Column(Modifier.fillMaxWidth().glass(Lg.c, RoundedCornerShape(22.dp)).padding(horizontal = 18.dp, vertical = 4.dp), content = content)
}

/** Günlük: girişlerin kaydı, Tümü / Hatalar süzgeci. */
@Composable
fun LogScreen(onBack: () -> Unit) {
    val c = Lg.c
    var errorsOnly by rememberSaveable { mutableStateOf(false) }
    SubPage("Günlük", onBack, action = {
        Text("Temizle", style = LgType.section, color = c.brandText,
            modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { Entry.clear() }.padding(horizontal = 12.dp, vertical = 10.dp))
    }) {
        val saved = Entry.log.count { it.kind == LogLine.Kind.OK }
        val errs = Entry.log.count { it.kind == LogLine.Kind.ERROR }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Başarılı" to saved, "Hata" to errs, "Toplam" to Entry.log.size).forEach { (k, v) ->
                Column(Modifier.weight(1f).glass(c, RoundedCornerShape(16.dp)).padding(12.dp)) {
                    Text(k, style = LgType.caption, color = c.inkMuted)
                    Text("$v", style = LgType.numLg.copy(fontSize = 24.sp), color = c.ink)
                }
            }
        }
        Row(Modifier.padding(vertical = 12.dp).clip(RoundedCornerShape(14.dp)).background(c.glassFillStrong).padding(3.dp)) {
            listOf(false to "Tümü", true to "Hatalar").forEach { (v, t) ->
                val on = errorsOnly == v
                Text(t, style = LgType.section, color = if (on) c.ink else c.inkMuted,
                    modifier = Modifier.clip(RoundedCornerShape(11.dp)).background(if (on) Color.White else Color.Transparent)
                        .clickable { errorsOnly = v }.padding(horizontal = 16.dp, vertical = 8.dp))
            }
        }
        val today = Entry.today()
        val list = Entry.log.filter { !errorsOnly || it.kind == LogLine.Kind.ERROR || it.kind == LogLine.Kind.WARN }
        Column(Modifier.weight(1f).fillMaxWidth().glass(c, RoundedCornerShape(22.dp)).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp)) {
            if (list.isEmpty()) Text("Henüz kayıt yok. Girişler burada görünecek.", style = LgType.bodySm, color = c.inkFaint,
                modifier = Modifier.padding(vertical = 16.dp))
            list.forEachIndexed { i, l ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (l.day.isBlank() || l.day == today) l.time else "${l.day} ${l.time.take(5)}", style = LgType.version.copy(fontSize = 13.sp), color = c.inkMuted)
                    Spacer(Modifier.width(10.dp))
                    Dot(kindColor(l.kind), 7)
                    Spacer(Modifier.width(8.dp))
                    Text(l.text, style = LgType.bodySm, color = c.ink, modifier = Modifier.weight(1f))
                    Text(kindName(l.kind), style = LgType.caption, color = kindText(l.kind))
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }
}

/** Ayarlar: her değişiklik anında kaydedilir. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = Lg.c
    val ctx = LocalContext.current
    var s by remember { mutableStateOf(Settings.load(ctx)) }
    fun set(n: Settings) { s = n; n.save(ctx) }

    SubPage("Ayarlar", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Group("Trafo") {
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LgTextField("Kademe", s.kademe, { set(s.copy(kademe = it.trim())) }, Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                    LgTextField("Yağ sıcaklığı (°C)", s.yag, { set(s.copy(yag = it.trim())) }, Modifier.weight(1f), keyboardType = KeyboardType.Decimal)
                }
                Text("Saat başı satırlarına girilir; gün boyu kullanılır.", style = LgType.bodySm, color = c.inkFaint, modifier = Modifier.padding(bottom = 12.dp))
            }
            Group("Giriş") {
                ToggleRow("Test modu", s.testMode, desc = "Kutular doldurulur, + basılmaz") { set(s.copy(testMode = it)) }
            }
            Group("Tablet") {
                ToggleRow("Ekran açık kalsın", s.keepScreenOn, desc = "Uygulama açıkken ekran kararmaz") { set(s.copy(keepScreenOn = it)) }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                ToggleRow("Alarm sesi", s.alarm, desc = "Oturum düşünce ya da bir saat girilemeyince çalar") { set(s.copy(alarm = it)) }
            }
            Group("Uygulama") {
                Row(Modifier.padding(vertical = 12.dp)) {
                    Text("Sürüm", style = LgType.body, color = c.ink, modifier = Modifier.weight(1f))
                    Text(BuildConfig.VERSION_NAME, style = LgType.version, color = c.inkMuted)
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                Column(Modifier.padding(vertical = 12.dp)) { UpdateSection() }
            }
        }
    }
}

@Composable
private fun UpdateSection() {
    val c = Lg.c
    val ctx = LocalContext.current
    val u = rememberUpdateState()
    val status = when (u) {
        UpdateState.Checking -> "Denetleniyor…"
        UpdateState.UpToDate -> "Güncel sürümü kullanıyorsun"
        UpdateState.Failed -> "Denetlenemedi: ${Updater.lastError.ifBlank { "bilinmeyen hata" }}"
        is UpdateState.Available -> "Yeni sürüm hazır: ${u.info.name}"
        is UpdateState.Downloading -> "İndiriliyor · %${u.percent}"
        is UpdateState.Installing -> "Kuruluyor…"
        UpdateState.Idle -> "Sürüm ${BuildConfig.VERSION_NAME}"
    }
    Text(status, style = LgType.bodySm, color = c.inkMuted, modifier = Modifier.padding(bottom = 6.dp))
    val busy = u is UpdateState.Checking || u is UpdateState.Downloading || u is UpdateState.Installing
    LgButton(if (u is UpdateState.Available) "Güncelle" else "Güncellemeleri denetle", {
        if (u is UpdateState.Available) startUpdate(ctx) else Updater.check(force = true)
    }, kind = BtnKind.PRIMARY, enabled = !busy)
}
