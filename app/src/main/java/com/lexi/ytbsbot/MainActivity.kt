package com.lexi.ytbsbot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.lexi.ytbsbot.ui.AppTheme
import com.lexi.ytbsbot.ui.DamlaApp
import com.lexi.ytbsbot.update.Updater

/** Tek damla arayüzü (tablet yatay). */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT), SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        com.lexi.ytbsbot.ytbs.Entry.init(applicationContext)
        com.lexi.ytbsbot.ytbs.Sheets.init(filesDir)
        setContent {
            AppTheme {
                // Bot çalışırken ana ekranda geri: uygulamayı kapatma, arka plana al (YTBS sayfası açık kalsın).
                // Bölümlerdeki geri tuşunu "Tek damla" kendisi karşılar (ana ekrana döner).
                BackHandler(enabled = com.lexi.ytbsbot.ytbs.Auto.running) { moveTaskToBack(true) }
                DamlaApp()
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
