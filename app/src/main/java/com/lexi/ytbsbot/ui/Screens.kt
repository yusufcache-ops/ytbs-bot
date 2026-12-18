package com.lexi.ytbsbot.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.content.Intent
import androidx.compose.runtime.LaunchedEffect
import com.lexi.ytbsbot.ytbs.Entry
import com.lexi.ytbsbot.ytbs.Auto
import com.lexi.ytbsbot.ytbs.Alarm
import com.lexi.ytbsbot.ocr.Reader
import com.lexi.ytbsbot.ytbs.LogLine
import com.lexi.ytbsbot.ytbs.Page as YtbsPage
import com.lexi.ytbsbot.ytbs.Reading
import com.lexi.ytbsbot.ytbs.Values
import com.lexi.ytbsbot.ytbs.Sheet
import com.lexi.ytbsbot.ytbs.SheetRow
import com.lexi.ytbsbot.ytbs.Sheets
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.draw.alpha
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
import com.lexi.ytbsbot.data.Account
import com.lexi.ytbsbot.data.Accounts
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
        Auto.warning.isNotEmpty() -> Quad(c.danger.copy(alpha = 0.12f), c.dangerText, c.danger, "Uyarı")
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

/** Başlat / Durdur butonu; dar ekranda yalnızca ikon. */
@Composable
private fun StartStop(running: Boolean, label: Boolean, onClick: () -> Unit) {
    val c = Lg.c
    val shape = RoundedCornerShape(12.dp)
    val fg = if (running) c.dangerText else Color.White
    Row((if (running) Modifier.clip(shape).background(c.danger.copy(alpha = 0.08f)).border(1.dp, c.danger.copy(alpha = 0.18f), shape)
        else Modifier.shadow(6.dp, shape, ambientColor = c.brand.copy(alpha = 0.7f), spotColor = c.brand.copy(alpha = 0.7f)).clip(shape).background(c.brand))
        .clickable(onClick = onClick).height(36.dp).then(if (label) Modifier.padding(start = 10.dp, end = 12.dp) else Modifier.width(40.dp)),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        androidx.compose.material3.Icon(if (running) LgIcons.Stop else LgIcons.Play, if (running) "Durdur" else "Başlat", tint = fg, modifier = Modifier.size(16.dp))
        if (label) { Spacer(Modifier.width(6.dp)); Text(if (running) "Durdur" else "Başlat", style = LgType.section, color = fg, maxLines = 1) }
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
    Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(Color.White.copy(alpha = 0.5f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center) {
        androidx.compose.material3.Icon(icon, label, tint = Color(0xFF34405C), modifier = Modifier.size(19.dp))
    }
}

/** Ana ekran: üstte test şeridi ve bot paneli, altta canlı YTBS sayfası. */
@Composable
fun BotScreen(onSettings: () -> Unit, onLog: () -> Unit, onValues: () -> Unit = {}) {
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
    // Geri sayım için saniyede bir yenile
    val clock = remember { mutableStateOf(java.time.LocalDateTime.now()) }
    LaunchedEffect(Unit) { while (true) { clock.value = java.time.LocalDateTime.now(); delay(1000) } }
    // Panelin geri kalanı yalnızca dilim değişince (15 dakikada bir) yeniden çizilir; saniyelik sayaç kendi yazısında
    val slot by remember { androidx.compose.runtime.derivedStateOf { Values.slot(clock.value) } }

    fun enter() {
        val r = Reading(Values.normalize(yg) ?: "", Values.normalize(og) ?: "", Values.normalize(mw) ?: "")
        val err = Values.check(r)
        if (err != null) { Entry.note("Giriş yapılmadı: $err", LogLine.Kind.ERROR); return }
        val now = java.time.LocalDateTime.now()
        scope.launch { Entry.run(r, s.kademe, s.yag, s.testMode, now) }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 520 // tablet
        val scan = Auto.scan
        // Yeni okuma gelince kutulara yansıt; okunamayan değer boş kalır (eski değer yanıltmasın)
        LaunchedEffect(scan) { if (scan != null) { yg = scan.yg ?: ""; og = scan.og ?: ""; mw = scan.mw ?: "" } }

        fun startStop() { if (Auto.running) Auto.stop() else Auto.start(ctx) }
        fun readScreen() {
            scope.launch {
                reading = true
                try {
                    // Tutmazsa kısa arayla iki kez daha dener (ilk kare gecikebilir, ekran o an yenileniyor olabilir)
                    var res = Auto.readOnce(ctx)
                    for (i in 1..2) { if (res.second == null) break; delay(1500); res = Auto.readOnce(ctx) }
                    val (r, why) = res
                    if (why == null && r != null) Entry.note("Okuma: YG ${r.yg} · OG ${r.og} · MW ${r.mw}", LogLine.Kind.OK)
                    else Entry.note("Okunamadı: $why", LogLine.Kind.WARN)
                } finally { reading = false }
            }
        }

        // Tek, sıkışık panel: durum satırı, değerler, bilgi satırı
        Column(Modifier.padding(start = 8.dp, end = 8.dp, top = 8.dp).fillMaxWidth().glass(c, RoundedCornerShape(18.dp)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // 1) Durum: ikon, rozet, sıradaki giriş, Günlük, Ayarlar, Başlat / Durdur
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTile(28)
                StatusBadge(Entry.busy)
                Countdown(clock, wide, Modifier.weight(1f).padding(start = 2.dp))
                IconBtn(LgIcons.Chart, "Değerler", onValues)
                IconBtn(LgIcons.ListIcon, "Günlük", onLog)
                IconBtn(LgIcons.Settings, "Ayarlar", onSettings)
                StartStop(Auto.running, label = wide) { startStop() }
            }
            if (open) {
                // Uyarı: oturum düştü ya da saat girilemedi
                if (Auto.sessionLost || Auto.warning.isNotEmpty() || Auto.missed.isNotEmpty()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.danger.copy(alpha = 0.08f))
                    .border(1.dp, c.danger.copy(alpha = 0.22f), RoundedCornerShape(12.dp)).padding(start = 10.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(LgIcons.Alert, null, tint = c.dangerText, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (Auto.sessionLost) "YTBS oturumu düştü. Aşağıdaki sayfadan giriş yap; bot kaldığı yerden devam eder."
                        else if (Auto.warning.isNotEmpty()) Auto.warning
                        else "${Auto.missed.joinToString(", ")}: ${Auto.missedWhy}",
                        style = LgType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = Color(0xFF8E1A28), maxLines = 3,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    if (Alarm.ringing) Text("Sustur", style = LgType.caption, color = Color.White,
                        modifier = Modifier.padding(start = 6.dp).clip(RoundedCornerShape(10.dp)).background(c.danger).clickable { Alarm.stop() }.padding(horizontal = 10.dp, vertical = 8.dp))
                    if (!Auto.sessionLost && Auto.warning.isEmpty()) Text("Tamam", style = LgType.caption, color = c.brandText,
                        modifier = Modifier.padding(start = 4.dp).clip(RoundedCornerShape(10.dp)).clickable { Auto.dismissMissed() }.padding(horizontal = 10.dp, vertical = 8.dp))
                }
                // Kademe ya da yağ girilmemiş: saat başı satırları eksik girilir
                if (s.kademe.isBlank() || s.yag.isBlank()) Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.warning.copy(alpha = 0.14f))
                    .clickable(onClick = onSettings).padding(horizontal = 10.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Icon(LgIcons.Alert, null, tint = c.warningText, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Kademe ve yağ sıcaklığı girilmemiş; saat başı girişi yapılmaz. Girmek için dokun.",
                        style = LgType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = c.warningText, modifier = Modifier.weight(1f))
                }
                // 2) Değerler: okunan değer kutuda görünür, elle de değiştirilebilir
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ValueField("YG kV", yg, "161,28", scan != null, scan?.ygC, Modifier.weight(1f)) { yg = it }
                    ValueField("OG kV", og, "32,44", scan != null, scan?.ogC, Modifier.weight(1f)) { og = it }
                    ValueField("MW", mw, "7,9", scan != null, scan?.mwC, Modifier.weight(1f)) { mw = it }
                    Box(Modifier.size(44.dp).clip(RoundedCornerShape(12.dp)).background(c.brand.copy(alpha = 0.08f)).clickable(enabled = !reading) { readScreen() },
                        contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(LgIcons.Scan, "Laptoptan oku",
                            tint = c.brandText.copy(alpha = if (reading) 0.4f else 1f), modifier = Modifier.size(22.dp))
                    }
                    val shape = RoundedCornerShape(12.dp)
                    val bg = if (s.testMode) c.warning else c.brand
                    Box(Modifier.width(if (wide) 124.dp else 64.dp).height(44.dp).alpha(if (Entry.busy) 0.5f else 1f)
                        .shadow(6.dp, shape, ambientColor = bg.copy(alpha = 0.7f), spotColor = bg.copy(alpha = 0.7f)).clip(shape).background(bg)
                        .clickable(enabled = !Entry.busy) { enter() }, contentAlignment = Alignment.Center) {
                        Text(if (Entry.busy) "…" else (if (s.testMode) "Dene" else "Gir") + if (wide) " $slot" else "",
                            style = LgType.button.copy(fontSize = 15.sp), color = if (s.testMode) Color(0xFF3D2600) else Color.White, maxLines = 1)
                    }
                }
                // 3) Bilgi: son giriş, sayfayı yenile, test modu (açıkken buton sarı ve "Dene" yazar)
                Row(Modifier.height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                    val last = Entry.last
                    if (last != null) {
                        val (a, col) = when (val r = last.result) {
                            is com.lexi.ytbsbot.ytbs.Result.Saved -> "kaydedildi, doğrulandı" to c.success
                            is com.lexi.ytbsbot.ytbs.Result.Tested -> "dolduruldu, + basılmadı" to c.warning
                            is com.lexi.ytbsbot.ytbs.Result.Failed -> "yapılamadı: ${r.reason}" to c.danger
                            com.lexi.ytbsbot.ytbs.Result.LoggedOut -> "yapılamadı: oturum kapalı" to c.danger
                        }
                        Dot(col, 7)
                        Spacer(Modifier.width(7.dp))
                        Text(androidx.compose.ui.text.buildAnnotatedString {
                            pushStyle(androidx.compose.ui.text.SpanStyle(color = c.inkFaint)); append("Son "); pop()
                            pushStyle(androidx.compose.ui.text.SpanStyle(fontFamily = JetBrainsMono)); append(last.slot); pop()
                            append(" $a")
                        }, style = LgType.bodySm.copy(fontSize = 12.sp), color = c.inkMuted, maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    } else Text("Başlat: 15 dakikada bir okur ve girer", style = LgType.bodySm.copy(fontSize = 12.sp),
                        color = c.inkFaint, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).clickable { YtbsPage.view(ctx).loadUrl(YtbsPage.HOME) }, contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(LgIcons.Refresh, "YTBS sayfasını yenile", tint = c.inkMuted, modifier = Modifier.size(16.dp))
                    }
                    Text("Test", style = LgType.caption, color = c.inkMuted, modifier = Modifier.padding(start = 6.dp, end = 6.dp))
                    LgToggle(s.testMode, onColor = c.warning, small = true) { s = s.copy(testMode = !s.testMode).also { it.save(ctx) } }
                }
            }
        }

        // Daralt / genişlet tutamacı
        Box(Modifier.fillMaxWidth().height(16.dp).clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { open = !open },
            contentAlignment = Alignment.Center) {
            Box(Modifier.width(36.dp).height(4.dp).clip(RoundedCornerShape(999.dp)).background(Color(0xFFB9C1D2)))
        }

        // Giriş sayfası açıkken: kayıtlı kullanıcılar; dokununca kullanıcı adı ve şifre doldurulur
        if (YtbsPage.atLogin) LoginStrip(onSettings)

        // Canlı YTBS sayfası: panelle aynı kenar boşluğunda, yuvarlak köşeli kart
        val card = RoundedCornerShape(18.dp)
        Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
            .shadow(10.dp, card, ambientColor = Color(0x2E2F6BF0), spotColor = Color(0x2E2F6BF0)).clip(card).background(Color.White)
            .border(1.dp, Color(0xFF0E1A33).copy(alpha = 0.08f), card)) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { context -> YtbsPage.view(context).also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Sıradaki giriş ve geri sayım. Saati yalnızca bu yazı okur: saniyede bir yalnızca o yeniden çizilir. */
@Composable
private fun Countdown(clock: androidx.compose.runtime.State<java.time.LocalDateTime>, wide: Boolean, modifier: Modifier) {
    val c = Lg.c
    val now = clock.value
    val left = 900 - ((now.minute % 15) * 60 + now.second)
    Text(androidx.compose.ui.text.buildAnnotatedString {
        append(Values.slot(now.plusSeconds(left.toLong())))
        if (Auto.running) { pushStyle(androidx.compose.ui.text.SpanStyle(color = c.identityText)); append(" · ${left / 60}:${"%02d".format(left % 60)}"); pop() }
        else if (wide) { pushStyle(androidx.compose.ui.text.SpanStyle(color = c.inkFaint)); append(" · beklemede"); pop() }
    }, style = LgType.version, color = c.ink, maxLines = 1, softWrap = false, modifier = modifier)
}

/** Giriş şeridi: YTBS giriş sayfası açıkken görünür. Kullanıcıya dokununca kutular doldurulur; doğrulama kodu ve Giriş elle. */
@Composable
private fun LoginStrip(onSettings: () -> Unit) {
    val c = Lg.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts = remember { Accounts.load(ctx) }
    var filled by remember { mutableStateOf<Int?>(null) }
    Row(Modifier.padding(start = 8.dp, end = 8.dp, bottom = 8.dp).fillMaxWidth().glass(c, RoundedCornerShape(14.dp)).padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(LgIcons.User, null, tint = c.inkMuted, modifier = Modifier.size(16.dp))
        Text("Giriş", style = LgType.caption, color = c.inkMuted, modifier = Modifier.padding(start = 6.dp, end = 8.dp))
        if (accounts.isEmpty()) Text("Kayıtlı kullanıcı yok. Eklemek için dokun.", style = LgType.bodySm.copy(fontSize = 12.sp), color = c.brandText,
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).clickable(onClick = onSettings).padding(vertical = 9.dp))
        else Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            accounts.forEachIndexed { i, a ->
                val on = filled == i
                Text(a.name, style = LgType.section.copy(fontSize = 13.sp), color = if (on) Color.White else c.brandText, maxLines = 1,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (on) c.brand else c.brand.copy(alpha = 0.08f)).clickable {
                        scope.launch {
                            val why = runCatching { YtbsPage.fillLogin(a.user, a.pass) }.getOrElse { it.message ?: "sayfa hazır değil" }
                            filled = if (why == null) i else null
                            if (why == null) Entry.note("Giriş bilgileri dolduruldu: ${a.name}. Doğrulama kodunu girip Giriş'e bas.", LogLine.Kind.OK)
                            else Entry.note("Giriş bilgileri doldurulamadı: $why", LogLine.Kind.WARN)
                        }
                    }.padding(horizontal = 12.dp, vertical = 9.dp))
            }
        }
    }
}

/** Yazı kutusu (ad, kullanıcı adı, şifre): içinde küçük etiket. Şifre gizli yazılır. */
@Composable
private fun TextBox(label: String, value: String, hint: String, modifier: Modifier, password: Boolean = false, onChange: (String) -> Unit) {
    val c = Lg.c
    val shape = RoundedCornerShape(12.dp)
    androidx.compose.foundation.text.BasicTextField(
        value, { onChange(it.replace("\n", "")) }, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = if (password) KeyboardType.Password else KeyboardType.Text, autoCorrectEnabled = false),
        visualTransformation = if (password) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
        textStyle = LgType.bodySm.copy(fontSize = 15.sp, lineHeight = 18.sp, color = c.ink),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(c.brand),
        modifier = modifier.height(44.dp).clip(shape).background(Color.White.copy(alpha = 0.85f)).border(1.dp, Color(0xFF0E1A33).copy(alpha = 0.12f), shape),
        decorationBox = { inner ->
            Column(Modifier.fillMaxSize().padding(start = 9.dp, end = 8.dp), verticalArrangement = Arrangement.Center) {
                Text(label, style = LgType.caption.copy(fontSize = 10.sp, lineHeight = 12.sp), color = c.inkMuted, maxLines = 1)
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(hint, style = LgType.bodySm.copy(fontSize = 15.sp, lineHeight = 18.sp), color = c.inkFaint.copy(alpha = 0.6f), maxLines = 1, softWrap = false)
                    inner()
                }
            }
        },
    )
}

/** Değer kutusu: içinde küçük etiket ve okuma güveni noktası, altında sayı. Okunan değer buraya gelir, elle de yazılabilir. */
@Composable
private fun ValueField(label: String, value: String, hint: String, read: Boolean, conf: Int?, modifier: Modifier, onChange: (String) -> Unit) {
    val c = Lg.c
    val shape = RoundedCornerShape(12.dp)
    val dot = when {
        !read -> null
        value.isEmpty() -> c.danger
        conf == null || conf >= 90 -> c.success
        conf >= 80 -> c.warning
        else -> c.danger
    }
    androidx.compose.foundation.text.BasicTextField(
        value, { v -> onChange(v.filter { it.isDigit() || it == ',' || it == '.' }) }, singleLine = true,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Decimal),
        textStyle = LgType.version.copy(fontSize = 15.sp, lineHeight = 18.sp, color = c.ink),
        cursorBrush = androidx.compose.ui.graphics.SolidColor(c.brand),
        modifier = modifier.height(44.dp).clip(shape).background(Color.White.copy(alpha = 0.85f)).border(1.dp, Color(0xFF0E1A33).copy(alpha = 0.12f), shape),
        decorationBox = { inner ->
            Column(Modifier.fillMaxSize().padding(start = 9.dp, end = 8.dp), verticalArrangement = Arrangement.Center) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(label, style = LgType.caption.copy(fontSize = 10.sp, lineHeight = 12.sp), color = c.inkMuted, maxLines = 1, modifier = Modifier.weight(1f))
                    if (dot != null) {
                        if (conf != null && value.isNotEmpty()) Text("%$conf", style = LgType.numSm.copy(fontSize = 9.sp, lineHeight = 12.sp), color = c.inkFaint, maxLines = 1, modifier = Modifier.padding(end = 3.dp))
                        Dot(dot, 6)
                    }
                }
                Box(contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text(if (read) "—" else hint, style = LgType.version.copy(fontSize = 15.sp, lineHeight = 18.sp),
                        color = if (read) c.dangerText else c.inkFaint.copy(alpha = 0.6f), maxLines = 1, softWrap = false)
                    inner()
                }
            }
        },
    )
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
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 8.dp)) {
        Row(Modifier.padding(top = 8.dp, bottom = 8.dp).fillMaxWidth().glass(c, RoundedCornerShape(18.dp)).padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBtn(LgIcons.Back, "Geri", onBack)
            Text(title, style = LgType.heading.copy(fontSize = 16.sp, lineHeight = 20.sp), color = c.ink, maxLines = 1, modifier = Modifier.weight(1f).padding(start = 10.dp))
            action?.invoke()
        }
        content()
    }
}

/** Ayar grubu: küçük başlık ve cam kart. */
@Composable
private fun Group(title: String, modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(modifier) {
        Text(title, style = LgType.caption, color = Lg.c.inkMuted, modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 6.dp))
        Column(Modifier.fillMaxWidth().glass(Lg.c, RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 2.dp), content = content)
    }
}

/** Ayar satırı: başlık, tek satır açıklama, sağda küçük anahtar. Satırın tamamı dokunulabilir. */
@Composable
private fun SetRow(title: String, desc: String, on: Boolean, first: Boolean = false, onChange: (Boolean) -> Unit) {
    val c = Lg.c
    if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
    Row(Modifier.fillMaxWidth().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { onChange(!on) }
        .padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = LgType.section, color = c.ink, maxLines = 1)
            Text(desc, style = LgType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = c.inkFaint, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(10.dp))
        LgToggle(on, small = true) { onChange(!on) }
    }
}

/** Günlük: türüne göre süzülen, güne göre ayrılmış sıkışık kayıt listesi. */
@Composable
fun LogScreen(onBack: () -> Unit) {
    val c = Lg.c
    var filter by rememberSaveable { mutableStateOf("") } // "" = tümü, yoksa tür adı
    SubPage("Günlük", onBack, action = {
        Text("Temizle", style = LgType.caption, color = c.brandText,
            modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable { Entry.clear() }.padding(horizontal = 12.dp, vertical = 9.dp))
    }) {
        Column(Modifier.weight(1f).fillMaxWidth().glass(c, RoundedCornerShape(18.dp)).padding(horizontal = 10.dp, vertical = 8.dp)) {
            // Süzgeç ve sayılar tek satırda
            Row(Modifier.clip(RoundedCornerShape(11.dp)).background(c.glassFillStrong).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                listOf(Triple("", "Tümü", null), Triple("OK", "Başarılı", c.success), Triple("WARN", "Uyarı", c.warning), Triple("ERROR", "Hata", c.danger)).forEach { (key, label, dot) ->
                    val on = filter == key
                    val n = if (key.isEmpty()) Entry.log.size else Entry.log.count { it.kind.name == key }
                    Row(Modifier.clip(RoundedCornerShape(9.dp)).background(if (on) Color.White else Color.Transparent).clickable { filter = key }
                        .padding(horizontal = 8.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (dot != null) { Dot(dot, 5); Spacer(Modifier.width(4.dp)) }
                        Text(label, style = LgType.caption.copy(fontSize = 11.sp, lineHeight = 14.sp), color = if (on) c.ink else c.inkMuted, maxLines = 1)
                        Text(" $n", style = LgType.numSm.copy(fontSize = 10.sp, lineHeight = 14.sp), color = c.inkFaint, maxLines = 1)
                    }
                }
            }
            val today = Entry.today()
            val list = Entry.log.filter { filter.isEmpty() || it.kind.name == filter }
            if (list.isEmpty()) Text(if (Entry.log.isEmpty()) "Henüz kayıt yok. Girişler burada görünecek." else "Bu türde kayıt yok.",
                style = LgType.bodySm.copy(fontSize = 12.sp), color = c.inkFaint, modifier = Modifier.padding(vertical = 10.dp))
            // Yalnızca ekrandaki satırlar çizilir (500 kayıtta da akıcı kalsın)
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                items(list.size) { n ->
                    val l = list[n]
                    if (n == 0 || list[n - 1].day != l.day)
                        Text(if (l.day.isBlank() || l.day == today) "Bugün" else l.day, style = LgType.caption.copy(fontSize = 10.sp, lineHeight = 12.sp), color = c.inkFaint,
                            modifier = Modifier.padding(top = 8.dp, bottom = 1.dp))
                    Row(Modifier.padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                        Text(l.time, style = LgType.numSm.copy(fontSize = 11.sp, lineHeight = 16.sp), color = c.inkFaint)
                        Box(Modifier.padding(start = 7.dp, end = 7.dp, top = 5.dp)) { Dot(kindColor(l.kind), 5) }
                        Text(l.text, style = LgType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = if (l.kind == LogLine.Kind.ERROR) c.dangerText else c.ink, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Android izinlerinin o anki durumu. */
private data class Perms(val notifications: Boolean, val battery: Boolean, val install: Boolean) {
    companion object {
        fun read(ctx: android.content.Context) = Perms(
            notifications = (ctx.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as android.app.NotificationManager).areNotificationsEnabled(),
            battery = (ctx.getSystemService(android.content.Context.POWER_SERVICE) as android.os.PowerManager).isIgnoringBatteryOptimizations(ctx.packageName),
            install = ctx.packageManager.canRequestPackageInstalls(),
        )
    }
}

/** Ayarlar: her değişiklik anında kaydedilir. */
@Composable
fun SettingsScreen(onBack: () -> Unit) {
    val c = Lg.c
    val ctx = LocalContext.current
    var s by remember { mutableStateOf(Settings.load(ctx)) }
    fun set(n: Settings) { s = n; n.save(ctx) }

    // İzin durumları: ayar sayfasından dönünce yeniden okunur
    var perms by remember { mutableStateOf(Perms.read(ctx)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val o = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) perms = Perms.read(ctx) }
        owner.lifecycle.addObserver(o)
        onDispose { owner.lifecycle.removeObserver(o) }
    }
    fun open(i: Intent) { runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { Toast.makeText(ctx, "Ayar sayfası açılamadı", Toast.LENGTH_SHORT).show() } }
    val askNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        perms = Perms.read(ctx)
        // Android pencereyi göstermediyse (daha önce reddedilmiş) ayar sayfasını aç
        if (!ok) open(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName))
    }
    val general: @Composable (Modifier) -> Unit = { m ->
        Group("Genel", m) {
            SetRow("Alarm sesi", "Oturum düşünce ya da saat girilemeyince", s.alarm, first = true) { set(s.copy(alarm = it)) }
            SetRow("Ekran açık kalsın", "Uygulama açıkken ekran kararmaz", s.keepScreenOn) { on ->
                set(s.copy(keepScreenOn = on))
                (ctx as? Activity)?.window?.let { w -> val f = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON; if (on) w.addFlags(f) else w.clearFlags(f) }
            }
        }
    }
    val permissions: @Composable (Modifier) -> Unit = { m ->
        Group("İzinler", m) {
            SetRow("Bildirimler", "Bot çalışırken bildirim gösterir", perms.notifications, first = true) { on ->
                if (on && Build.VERSION.SDK_INT >= 33 && ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
                    askNotify.launch(Manifest.permission.POST_NOTIFICATIONS)
                else open(Intent(SysSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SysSettings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            SetRow("Pil tasarrufundan muaf", "Android botu arka planda durdurmasın", perms.battery) { on ->
                if (on) open(Intent(SysSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                else open(Intent(SysSettings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            }
            SetRow("Güncelleme kurma", "Yeni sürümü uygulama içinden kurar", perms.install) {
                open(Intent(SysSettings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${ctx.packageName}")))
            }
        }
    }

    // Kayıtlı YTBS kullanıcıları ve düzenleme formu
    var accounts by remember { mutableStateOf(Accounts.load(ctx)) }
    var editing by remember { mutableStateOf<Int?>(null) } // -1: yeni kullanıcı
    var form by remember { mutableStateOf(Account("", "", "")) }
    var show by remember { mutableStateOf(false) }
    fun store(list: List<Account>) {
        if (Accounts.save(ctx, list)) { accounts = list; editing = null }
        else Toast.makeText(ctx, "Kaydedilemedi", Toast.LENGTH_SHORT).show()
    }
    val users: @Composable () -> Unit = {
        Group("YTBS kullanıcıları · giriş sayfasında tek dokunuşla doldurulur") {
            accounts.forEachIndexed { i, a ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
                Row(Modifier.fillMaxWidth().clickable(interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {
                    editing = i; form = a; show = false
                }.padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(a.name, style = LgType.section, color = if (editing == i) c.brandText else c.ink, maxLines = 1)
                        Text("${a.user} · ••••••", style = LgType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = c.inkFaint, maxLines = 1)
                    }
                    androidx.compose.material3.Icon(LgIcons.Edit, "Düzenle", tint = c.inkMuted, modifier = Modifier.size(16.dp))
                }
            }
            if (accounts.isNotEmpty()) Box(Modifier.fillMaxWidth().height(1.dp).background(c.divider))
            val e = editing
            if (e == null) Row(Modifier.fillMaxWidth().clickable { editing = -1; form = Account("", "", ""); show = false }.padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.compose.material3.Icon(LgIcons.Plus, null, tint = c.brandText, modifier = Modifier.size(16.dp))
                Text("Kullanıcı ekle", style = LgType.section, color = c.brandText, modifier = Modifier.padding(start = 8.dp))
            } else Column(Modifier.padding(top = 8.dp, bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (e == -1) "Yeni kullanıcı" else "Düzenle: ${accounts.getOrNull(e)?.name ?: ""}", style = LgType.caption, color = c.inkMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextBox("Ad (şeritte görünür)", form.name, "Yusuf", Modifier.weight(1f)) { form = form.copy(name = it) }
                    TextBox("Kullanıcı adı", form.user, "YTBS kullanıcı adı", Modifier.weight(1.2f)) { form = form.copy(user = it.trim()) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextBox("Şifre", form.pass, "YTBS şifresi", Modifier.weight(1f), password = !show) { form = form.copy(pass = it) }
                    Text(if (show) "Gizle" else "Göster", style = LgType.section, color = c.brandText,
                        modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { show = !show }.padding(horizontal = 10.dp, vertical = 12.dp))
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val ok = form.name.isNotBlank() && form.user.isNotBlank() && form.pass.isNotEmpty()
                    Text("Kaydet", style = LgType.section, color = Color.White, modifier = Modifier.alpha(if (ok) 1f else 0.4f).clip(RoundedCornerShape(12.dp)).background(c.brand)
                        .clickable(enabled = ok) {
                            val a = form.copy(name = form.name.trim())
                            store(if (e == -1) accounts + a else accounts.mapIndexed { i, x -> if (i == e) a else x })
                        }.padding(horizontal = 16.dp, vertical = 10.dp))
                    Text("Vazgeç", style = LgType.section, color = c.inkMuted, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { editing = null }.padding(horizontal = 12.dp, vertical = 10.dp))
                    Spacer(Modifier.weight(1f))
                    if (e != -1) Text("Sil", style = LgType.section, color = c.dangerText, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.danger.copy(alpha = 0.08f))
                        .clickable { store(accounts.filterIndexed { i, _ -> i != e }) }.padding(horizontal = 14.dp, vertical = 10.dp))
                }
            }
        }
        Text("Şifreler yalnızca bu cihazda, şifreli saklanır.", style = LgType.caption.copy(fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
            color = c.inkFaint, modifier = Modifier.padding(start = 14.dp, top = 6.dp))
    }

    val scope = rememberCoroutineScope()
    var link by remember { mutableStateOf("") }      // bağlantı denemesinin sonucu
    var linkOk by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    SubPage("Ayarlar", onBack) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            Group("Laptop bağlantısı") {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ValueField("Laptop adresi", s.laptopHost, "192.168.1.20", false, null, Modifier.weight(1.6f)) { set(s.copy(laptopHost = it.replace(',', '.'))) }
                    ValueField("Anahtar", s.laptopKey, "6 hane", false, null, Modifier.weight(1f)) { set(s.copy(laptopKey = it.filter(Char::isDigit))) }
                }
                Row(Modifier.padding(top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Bul", style = LgType.section, color = c.brandText, modifier = Modifier.alpha(if (busy) 0.5f else 1f).clip(RoundedCornerShape(12.dp))
                        .background(c.brand.copy(alpha = 0.08f)).clickable(enabled = !busy) {
                            scope.launch {
                                busy = true; link = "Aranıyor…"; linkOk = false
                                val found = com.lexi.ytbsbot.ocr.Laptop.find()
                                if (found.isEmpty()) link = "Laptop bulunamadı. Program açık mı, aynı Wi-Fi'de mi? Adresi elle de yazabilirsin."
                                else { set(s.copy(laptopHost = found[0].host)); link = "Bulundu: ${found[0].name} (${found[0].host}). Şimdi anahtarı gir." }
                                busy = false
                            }
                        }.padding(horizontal = 14.dp, vertical = 9.dp))
                    Text("Dene", style = LgType.section, color = c.brandText, modifier = Modifier.alpha(if (busy) 0.5f else 1f).clip(RoundedCornerShape(12.dp))
                        .background(c.brand.copy(alpha = 0.08f)).clickable(enabled = !busy) {
                            scope.launch {
                                busy = true; link = "Deneniyor…"; linkOk = false
                                val r = com.lexi.ytbsbot.ocr.Laptop.check(s.laptopHost, s.laptopKey)
                                linkOk = r.isSuccess
                                link = r.fold({ "Bağlandı: $it" }, { "Bağlanamadı: ${it.message}" })
                                busy = false
                            }
                        }.padding(horizontal = 14.dp, vertical = 9.dp))
                    Text(link.ifEmpty { "Laptopta YTBS Ekran programını aç; adres ve anahtar orada yazar." }, style = LgType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp),
                        color = if (link.isEmpty()) c.inkFaint else if (linkOk) c.successText else c.inkMuted, modifier = Modifier.weight(1f))
                }
            }
            Group("Trafo · saat başı satırına girilir") {
                Row(Modifier.padding(vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ValueField("Kademe", s.kademe, "girilmedi", false, null, Modifier.weight(1f)) { set(s.copy(kademe = it.trim())) }
                    ValueField("Yağ sıcaklığı °C", s.yag, "girilmedi", false, null, Modifier.weight(1f)) { set(s.copy(yag = it.trim())) }
                }
            }
            users()
            general(Modifier); permissions(Modifier)
            Text("Açık bir izni kapatmak için Android'in ayar sayfası açılır.", style = LgType.caption.copy(fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal),
                color = c.inkFaint, modifier = Modifier.padding(start = 14.dp, top = 6.dp))
            Group("Uygulama") { UpdateSection() }
        }
    }
}

/** Sürüm ve güncelleme: tek satır, sağda küçük buton. */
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
        UpdateState.Idle -> "Güncellemeler GitHub'dan denetlenir"
    }
    val busy = u is UpdateState.Checking || u is UpdateState.Downloading || u is UpdateState.Installing
    val update = u is UpdateState.Available
    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("Sürüm ${BuildConfig.VERSION_NAME}", style = LgType.section, color = c.ink)
            Text(status, style = LgType.bodySm.copy(fontSize = 12.sp, lineHeight = 16.sp), color = c.inkFaint, maxLines = 2)
        }
        Spacer(Modifier.width(10.dp))
        Text(if (update) "Güncelle" else "Denetle", style = LgType.section, color = if (update) Color.White else c.brandText,
            modifier = Modifier.alpha(if (busy) 0.5f else 1f).clip(RoundedCornerShape(12.dp)).background(if (update) c.brand else c.brand.copy(alpha = 0.08f))
                .clickable(enabled = !busy) { if (update) startUpdate(ctx) else Updater.check(force = true) }.padding(horizontal = 14.dp, vertical = 9.dp))
    }
}


/**
 * Değerler: günlük değer kağıdı. Bot saat başı girişlerini buraya yazar; satıra dokunarak düzeltilir,
 * sıcaklık eklenir. Hava ve vardiya isimleri elle. Kağıtlar yalnızca bu cihazda saklanır.
 */
@Composable
fun ValuesScreen(onBack: () -> Unit) {
    val c = Lg.c
    val today = java.time.LocalDate.now()
    var day by rememberSaveable { mutableStateOf(Sheets.place(java.time.LocalDateTime.now()).first.toString()) }
    val d = java.time.LocalDate.parse(day)
    val v = Sheets.version
    var sheet by remember(day, v) { mutableStateOf(Sheets.load(d)) }
    var open by remember(day) { mutableStateOf<String?>(null) }
    var draft by remember { mutableStateOf(SheetRow()) }
    fun keep(n: Sheet) { sheet = n; Sheets.save(n) }
    val ctx = LocalContext.current
    // Bugünün ya da dünün kağıdı açılınca Nizip sıcaklığını ve havasını tamamla (elle girilenlere dokunmaz)
    LaunchedEffect(day) { if (!d.isBefore(today.minusDays(1))) runCatching { Sheets.fillWeather(d) } }
    fun share() {
        runCatching {
            val dir = java.io.File(ctx.cacheDir, "kagit").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
            val f = java.io.File(dir, "Değer Kağıdı ${d.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy"))}.xlsx")
            ctx.assets.open("deger-sablonu.xlsx").use { t -> f.outputStream().use { o -> com.lexi.ytbsbot.ytbs.SheetExcel.write(t, sheet, o) } }
            val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".paylas", f)
            val send = Intent(Intent.ACTION_SEND).setType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_SUBJECT, f.nameWithoutExtension).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            ctx.startActivity(Intent.createChooser(send, "Değer kağıdını paylaş").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }.onFailure { Toast.makeText(ctx, "Excel hazırlanamadı: ${it.message}", Toast.LENGTH_LONG).show() }
    }
    val blue = Color(0xFF0076BE); val dark = Color(0xFF006999); val light = Color(0xFFE6F1F9); val alt = Color(0xFFF5F9FC)
    val w = listOf(0.95f, 0.7f, 1.1f, 0.8f, 0.9f, 0.7f, 1f)
    @Composable fun androidx.compose.foundation.layout.RowScope.cell(t: String, i: Int, color: Color = c.ink, bold: Boolean = false, bg: Color = Color.Transparent, size: Int = 11) =
        Text(t, Modifier.weight(w[i]).background(bg).padding(vertical = 5.dp), style = LgType.numSm.copy(fontSize = size.sp, lineHeight = 14.sp,
            fontWeight = if (bold) androidx.compose.ui.text.font.FontWeight.Medium else androidx.compose.ui.text.font.FontWeight.Normal),
            color = color, textAlign = TextAlign.Center, maxLines = 1)
    val gun = d.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy · EEEE", java.util.Locale.forLanguageTag("tr")))

    SubPage("Değerler", onBack, action = {
        Row(Modifier.clip(RoundedCornerShape(12.dp)).background(c.brand).clickable { share() }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Icon(LgIcons.Share, null, tint = Color.White, modifier = Modifier.size(15.dp))
            Text("Excel", style = LgType.section, color = Color.White, modifier = Modifier.padding(start = 6.dp))
        }
    }) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Gün ve hava
            Column(Modifier.fillMaxWidth().glass(c, RoundedCornerShape(18.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(c.brand.copy(alpha = 0.08f)).clickable { day = d.minusDays(1).toString() },
                        contentAlignment = Alignment.Center) { androidx.compose.material3.Icon(LgIcons.Back, "Önceki gün", tint = c.brandText, modifier = Modifier.size(16.dp)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(gun.replaceFirstChar { it.uppercase() }.let { x -> x.substringBefore("· ") + "· " + x.substringAfter("· ").replaceFirstChar { it.uppercase() } },
                            style = LgType.section, color = c.ink, maxLines = 1)
                        Text("${sheet.filled} / 24 saat dolu · hava ${sheet.hava.ifBlank { "bekleniyor" }.lowercase(java.util.Locale.forLanguageTag("tr"))}",
                            style = LgType.bodySm.copy(fontSize = 12.sp), color = c.inkFaint, maxLines = 1)
                    }
                    val canNext = d.isBefore(today)
                    Box(Modifier.size(36.dp).alpha(if (canNext) 1f else 0.35f).clip(RoundedCornerShape(10.dp)).background(c.brand.copy(alpha = 0.08f))
                        .clickable(enabled = canNext) { day = d.plusDays(1).toString() }, contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Icon(LgIcons.ChevronRight, "Sonraki gün", tint = c.brandText, modifier = Modifier.size(16.dp))
                    }
                }
            }

            // Kağıt
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color.White).border(1.dp, Color(0x1F0E1A33), RoundedCornerShape(14.dp))) {
                Text("NİZİP OSB MOBİL TM · SAATLİK YÜK VE GERİLİM DEĞERLERİ", Modifier.fillMaxWidth().background(blue).padding(vertical = 6.dp),
                    style = LgType.caption.copy(fontSize = 10.sp), color = Color.White, textAlign = TextAlign.Center, maxLines = 1)
                Row(Modifier.background(dark)) { listOf("SAAT", "°C", "YG kV", "MW", "KADEME", "YAĞ", "OG kV").forEachIndexed { i, t -> cell(t, i, Color.White, true, size = 9) } }
                Sheet.HOURS.forEachIndexed { k, h ->
                    val x = sheet.row(h)
                    val on = open == h
                    Row(Modifier.background(if (on) c.brand.copy(alpha = 0.10f) else if (k % 2 == 1) alt else Color.White)
                        .clickable { if (on) open = null else { open = h; draft = x } }) {
                        cell(h, 0, dark, true, light)
                        listOf(x.sic, x.yg, x.mw, x.kademe, x.yag, x.og).forEachIndexed { i, t -> cell(t.ifEmpty { "·" }, i + 1, if (t.isEmpty()) Color(0xFFB9C1D2) else c.ink) }
                    }
                    if (on) Column(Modifier.fillMaxWidth().background(c.brand.copy(alpha = 0.05f)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ValueField("YG kV", draft.yg, "", false, null, Modifier.weight(1f)) { draft = draft.copy(yg = it) }
                            ValueField("MW", draft.mw, "", false, null, Modifier.weight(1f)) { draft = draft.copy(mw = it) }
                            ValueField("OG kV", draft.og, "", false, null, Modifier.weight(1f)) { draft = draft.copy(og = it) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            ValueField("Kademe", draft.kademe, "", false, null, Modifier.weight(1f)) { draft = draft.copy(kademe = it) }
                            ValueField("Yağ °C", draft.yag, "", false, null, Modifier.weight(1f)) { draft = draft.copy(yag = it) }
                            ValueField("Sıcaklık °C", draft.sic, "", false, null, Modifier.weight(1f)) { draft = draft.copy(sic = it) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("$h kaydet", style = LgType.section, color = Color.White, modifier = Modifier.clip(RoundedCornerShape(12.dp)).background(c.brand)
                                .clickable {
                                    fun n(t: String) = (Values.normalize(t) ?: t.trim())
                                    keep(sheet.copy(rows = sheet.rows + (h to SheetRow(n(draft.yg), n(draft.mw), n(draft.kademe), n(draft.yag), n(draft.og), n(draft.sic)))))
                                    open = null
                                }.padding(horizontal = 14.dp, vertical = 9.dp))
                            Text("Vazgeç", style = LgType.section, color = c.inkMuted, modifier = Modifier.clip(RoundedCornerShape(12.dp)).clickable { open = null }.padding(horizontal = 10.dp, vertical = 9.dp))
                        }
                    }
                }
                // Özet
                val rows = Sheet.HOURS.map { sheet.row(it) }
                val cols = listOf(Sheets.stats(rows.map { it.sic }, 0), Sheets.stats(rows.map { it.yg }, 2), Sheets.stats(rows.map { it.mw }, 1),
                    Sheets.stats(rows.map { it.kademe }, 0), Sheets.stats(rows.map { it.yag }, 0), Sheets.stats(rows.map { it.og }, 2))
                listOf("EN YÜKSEK", "EN DÜŞÜK", "ORTALAMA").forEachIndexed { r, a ->
                    Row(Modifier.background(light)) {
                        cell(a, 0, dark, true, size = 8)
                        cols.forEachIndexed { i, t -> val x = listOf(t.first, t.second, t.third)[r]; cell(if (r == 2 && i == 3) "—" else x.ifEmpty { "—" }, i + 1, dark) }
                    }
                }
            }
            Text(listOf("Saat başı değerleri YTBS tablosundan, sıcaklık ve hava Nizip için internetten kendiliğinden gelir. Satıra dokunarak düzeltebilirsin.", Sheets.weatherNote).filter { it.isNotBlank() }.joinToString(" "),
                style = LgType.caption.copy(fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = c.inkFaint, modifier = Modifier.padding(horizontal = 6.dp))

            // Vardiya teslim
            Column(Modifier.fillMaxWidth().glass(c, RoundedCornerShape(18.dp)).padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Vardiya teslim", style = LgType.caption, color = c.inkMuted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("00–08", "08–16", "16–24").forEachIndexed { i, a ->
                        TextBox(a, sheet.names[i], "ad soyad", Modifier.weight(1f)) { t -> keep(sheet.copy(names = sheet.names.toMutableList().also { it[i] = t })) }
                    }
                }
            }
        }
    }
}
