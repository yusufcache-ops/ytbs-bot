package com.lexi.ytbsbot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.lexi.ytbsbot.ui.AppTheme
import com.lexi.ytbsbot.ui.Backdrop
import com.lexi.ytbsbot.ui.NavBar
import com.lexi.ytbsbot.ui.SettingsScreen
import com.lexi.ytbsbot.ui.BotScreen
import com.lexi.ytbsbot.ui.UpdatePrompt
import com.lexi.ytbsbot.ui.softSwap
import com.lexi.ytbsbot.update.Updater

/** Tek ekran, iki sekme: Bot ve Ayarlar. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT), SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                var tab by rememberSaveable { mutableIntStateOf(0) }
                // Geri: Ayarlar'dan Stüdyo'ya döner; Stüdyo'daysa uygulamadan çıkar
                BackHandler(enabled = tab != 0) { tab = 0 }
                Backdrop {
                    AnimatedContent(tab, transitionSpec = { softSwap() }, label = "sekme") { t ->
                        if (t == 0) BotScreen() else SettingsScreen()
                    }
                    Box(Modifier.align(Alignment.BottomCenter)) { NavBar(tab) { tab = it } }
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
