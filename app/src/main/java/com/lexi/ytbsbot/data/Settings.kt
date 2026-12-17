package com.lexi.ytbsbot.data

import android.content.Context

/** Uygulama ayarları; telefonda saklanır. */
data class Settings(
    /** Saatlik satırda girilen trafo kademesi ve yağ sıcaklığı (günde bir kez güncellenir). */
    val kademe: String = "",
    val yag: String = "",
    /** Test modu: kutular doldurulur, "+" düğmesine basılmaz. */
    val testMode: Boolean = true,
    /** Ekran açık kalsın (tablet bu iş için ayrılmış). */
    val keepScreenOn: Boolean = true,
    /** Oturum düşünce alarm sesi çalsın. */
    val alarm: Boolean = true,
    /** Değerler nereden okunur: tabletteki RustDesk ekranından mı, laptoptaki programdan mı. */
    val laptop: Boolean = false,
    val laptopHost: String = "",
    val laptopKey: String = "",
) {
    fun save(ctx: Context) {
        prefs(ctx).edit().putString("kademe", kademe).putString("yag", yag)
            .putBoolean("test", testMode).putBoolean("ekran", keepScreenOn).putBoolean("alarm", alarm)
            .putBoolean("laptop", laptop).putString("laptopAdres", laptopHost).putString("laptopAnahtar", laptopKey).apply()
    }

    companion object {
        fun load(ctx: Context): Settings {
            val p = prefs(ctx); val d = Settings()
            return Settings(
                kademe = p.getString("kademe", "") ?: "",
                yag = p.getString("yag", "") ?: "",
                testMode = p.getBoolean("test", d.testMode),
                keepScreenOn = p.getBoolean("ekran", d.keepScreenOn),
                alarm = p.getBoolean("alarm", d.alarm),
                laptop = p.getBoolean("laptop", d.laptop),
                laptopHost = p.getString("laptopAdres", "") ?: "",
                laptopKey = p.getString("laptopAnahtar", "") ?: "",
            )
        }
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("ayarlar", Context.MODE_PRIVATE)
    }
}
