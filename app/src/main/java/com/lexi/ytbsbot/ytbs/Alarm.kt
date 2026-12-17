package com.lexi.ytbsbot.ytbs

import android.content.Context
import android.media.AudioAttributes
import android.media.Ringtone
import android.media.RingtoneManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** Oturum düşünce çalan alarm: cihazın alarm sesi, susturulana ya da oturum açılana kadar döner. */
object Alarm {
    var ringing by mutableStateOf(false); private set
    private var tone: Ringtone? = null

    fun start(ctx: Context) {
        if (ringing) return
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM) ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: run { Entry.note("Alarm sesi çalınamadı: cihazda alarm sesi tanımlı değil.", LogLine.Kind.WARN); return }
        tone = runCatching {
            RingtoneManager.getRingtone(ctx.applicationContext, uri)?.apply {
                audioAttributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                isLooping = true
                play()
            }
        }.getOrNull()
        ringing = tone != null
        if (!ringing) Entry.note("Alarm sesi çalınamadı.", LogLine.Kind.WARN)
    }

    fun stop() {
        runCatching { tone?.stop() }
        tone = null
        ringing = false
    }
}
