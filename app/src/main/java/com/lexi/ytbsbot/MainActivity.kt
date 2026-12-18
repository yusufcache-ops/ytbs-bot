package com.lexi.ytbsbot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.lexi.ytbsbot.ui.AppTheme
import com.lexi.ytbsbot.ui.Backdrop
import com.lexi.ytbsbot.ui.LogScreen
import com.lexi.ytbsbot.ui.SettingsScreen
import com.lexi.ytbsbot.ui.BotScreen
import com.lexi.ytbsbot.ui.ValuesScreen
import com.lexi.ytbsbot.ui.UpdatePrompt
import com.lexi.ytbsbot.ui.softSwap
import com.lexi.ytbsbot.update.Updater

/** Ana ekran; Ayarlar ve Günlük başlıktaki butonlarla açılır. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT), SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        com.lexi.ytbsbot.ytbs.Entry.init(applicationContext)
        com.lexi.ytbsbot.ytbs.Sheets.init(filesDir)
        setContent {
            AppTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                // Geri: Ayarlar / Günlük'ten ana ekrana döner
                BackHandler(enabled = tab != 0) { tab = 0 }
                // Bot çalışırken ana ekranda geri: uygulamayı kapatma, arka plana al (YTBS sayfası açık kalsın)
                BackHandler(enabled = tab == 0 && com.lexi.ytbsbot.ytbs.Auto.running) { moveTaskToBack(true) }
                Backdrop {
                    AnimatedContent(tab, transitionSpec = { softSwap() }, label = "ekran") { t ->
                        when (t) {
                            1 -> SettingsScreen { tab = 0 }
                            2 -> LogScreen { tab = 0 }
                            3 -> ValuesScreen { tab = 0 }
                            else -> BotScreen(onSettings = { tab = 1 }, onLog = { tab = 2 }, onValues = { tab = 3 })
                        }
                    }
                    UpdatePrompt()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        // Tablet bu iş için ayrılmış: istenirse ekran kapanmasın
        if (com.lexi.ytbsbot.data.Settings.load(this).keepScreenOn) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    override fun onStart() {
        super.onStart()
        Updater.check()
    }
}
