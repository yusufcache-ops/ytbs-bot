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

/** Ana ekran: üstte bot paneli, altta canlı YTBS sayfası. */
@Composable
fun BotScreen() {
    val c = Lg.c
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var s by remember { mutableStateOf(Settings.load(ctx)) }
    var yg by rememberSaveable { mutableStateOf("") }
    var og by rememberSaveable { mutableStateOf("") }
    var mw by rememberSaveable { mutableStateOf("") }
    var open by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(Unit) { s = Settings.load(ctx) }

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
        // Bot paneli
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp).fillMaxWidth().glass(c, RoundedCornerShape(Lg.radiusCard)).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("YTBS Bot", style = LgType.heading, color = c.ink, modifier = Modifier.weight(1f))
                if (s.testMode) Text("Test modu", style = LgType.caption, color = c.warningText,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).background(c.warning.copy(alpha = 0.15f)).padding(horizontal = 10.dp, vertical = 4.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (open) "Daralt" else "Aç", style = LgType.section, color = c.brandText,
                    modifier = Modifier.clip(RoundedCornerShape(999.dp)).clickable { open = !open }.padding(horizontal = 10.dp, vertical = 6.dp))
            }
            val last = Entry.log.firstOrNull()
            if (last != null) Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Dot(kindColor(last.kind))
                Spacer(Modifier.width(8.dp))
                Text("${last.time}  ${last.text}", style = LgType.bodySm, color = c.inkMuted, maxLines = 2)
            }
            Expandable(open) {
                Column {
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Num("YG kV", yg, "161,28", Modifier.weight(1f)) { yg = it }
                        Num("OG kV", og, "32,44", Modifier.weight(1f)) { og = it }
                        Num("MW", mw, "7,9", Modifier.weight(1f)) { mw = it }
                    }
                    Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Test modu", style = LgType.body, color = c.ink)
                            Text("Açıkken \"+\" düğmesine basılmaz", style = LgType.bodySm, color = c.inkFaint)
                        }
                        LgToggle(s.testMode) { s = s.copy(testMode = !s.testMode).also { it.save(ctx) } }
                    }
                    LgButton(if (Entry.busy) "Giriliyor…" else if (s.testMode) "Test et (${Values.slot(java.time.LocalDateTime.now())})" else "Şimdi gir (${Values.slot(java.time.LocalDateTime.now())})",
                        { enter() }, Modifier.padding(top = 10.dp), kind = BtnKind.PRIMARY, enabled = !Entry.busy)
                    // Son günlük satırları
                    Column(Modifier.padding(top = 10.dp).fillMaxWidth().heightIn(max = 140.dp).verticalScroll(rememberScrollState())) {
                        Entry.log.take(30).forEach { l ->
                            Row(Modifier.padding(vertical = 2.dp)) {
                                Text(l.time, style = LgType.numSm, color = c.inkFaint)
                                Spacer(Modifier.width(8.dp))
                                Text(l.text, style = LgType.bodySm, color = kindText(l.kind))
                            }
                        }
                    }
                }
            }
        }
        // Canlı YTBS sayfası
        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp).padding(bottom = 100.dp)
            .clip(RoundedCornerShape(Lg.radiusLg)).background(Color.White)) {
            androidx.compose.ui.viewinterop.AndroidView(
                factory = { context -> YtbsPage.view(context).also { (it.parent as? android.view.ViewGroup)?.removeView(it) } },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun Num(label: String, value: String, hint: String, modifier: Modifier, onChange: (String) -> Unit) {
    LgTextField(label, value, { v -> onChange(v.filter { it.isDigit() || it == ',' || it == '.' }) }, modifier,
        placeholder = hint, keyboardType = KeyboardType.Decimal)
}

@Composable
private fun kindColor(k: LogLine.Kind): Color = when (k) {
    LogLine.Kind.OK -> Lg.c.success; LogLine.Kind.WARN -> Lg.c.warning; LogLine.Kind.ERROR -> Lg.c.danger; LogLine.Kind.INFO -> Lg.c.brand
}

@Composable
private fun kindText(k: LogLine.Kind): Color = when (k) {
    LogLine.Kind.OK -> Lg.c.successText; LogLine.Kind.WARN -> Lg.c.warningText; LogLine.Kind.ERROR -> Lg.c.dangerText; LogLine.Kind.INFO -> Lg.c.inkMuted
}

/** Ayarlar: her değişiklik anında kaydedilir. */
@Composable
fun SettingsScreen() {
    val c = Lg.c
    val ctx = LocalContext.current
    var s by remember { mutableStateOf(Settings.load(ctx)) }
    fun set(n: Settings) { s = n; n.save(ctx) }

    Page(title = "Ayarlar") {
        Section("Trafo (saat başı satırı)") {
            LgTextField("Kademe", s.kademe, { set(s.copy(kademe = it.trim())) }, keyboardType = KeyboardType.Decimal)
            LgTextField("Yağ sıcaklığı (°C)", s.yag, { set(s.copy(yag = it.trim())) }, Modifier.padding(top = Lg.space3), keyboardType = KeyboardType.Decimal)
            Text("Günde bir kez gir; gün boyu saat başı satırlarında kullanılır.", style = LgType.bodySm, color = c.inkFaint, modifier = Modifier.padding(top = 8.dp))
        }
        Section("Giriş") {
            ToggleRow("Test modu", s.testMode, desc = "Kutular doldurulur, \"+\" düğmesine basılmaz") { set(s.copy(testMode = it)) }
        }
        Section("Tablet") {
            ToggleRow("Ekran açık kalsın", s.keepScreenOn) { set(s.copy(keepScreenOn = it)) }
        }
        Section("Uygulama") { UpdateSection() }
        Text("YTBS Bot ${BuildConfig.VERSION_NAME}", style = LgType.numSm, color = c.inkFaint, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = Lg.space5))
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
        UpdateState.Failed -> "Denetlenemedi, internet bağlantını kontrol et"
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
