package com.lexi.ytbsbot.ytbs

import java.time.LocalDateTime

/** Ekrandan (ya da elle) okunan ölçüm. Sayılar YTBS'nin beklediği gibi virgüllü metin. */
data class Reading(val yg: String, val og: String, val mw: String)

object Values {
    /** "160.5" -> "160,5"; boşlukları atar. Geçersizse null. */
    fun normalize(v: String): String? {
        val t = v.trim().replace(" ", "").replace('.', ',')
        return if (Regex("^-?\\d+(,\\d+)?$").matches(t)) t else null
    }

    fun number(v: String): Double? = v.trim().replace(',', '.').toDoubleOrNull()

    /** SCADA'da MW bazen eksiye düşüyor; YTBS'ye artı girilir: "-8,1" -> "8,1". */
    fun positive(v: String): String = v.trim().removePrefix("-").trim()

    /** Makul aralıkta mı? (PC botundaki sınırlar.) */
    fun check(r: Reading): String? {
        val yg = number(r.yg) ?: return "YG sayı değil"
        val og = number(r.og) ?: return "OG sayı değil"
        val mw = number(positive(r.mw)) ?: return "MW sayı değil"
        if (yg !in 120.0..175.0) return "YG aralık dışı ($yg)"
        if (og !in 25.0..40.0) return "OG aralık dışı ($og)"
        if (mw !in 0.0..40.0) return "MW aralık dışı ($mw)"
        return null
    }

    /**
     * YTBS giriş satırındaki 10 kutunun değerleri (PC botu kutu_degerleri ile aynı):
     * 0 YG, 1 "0", 2 -MW, 3 "0", 4 MW, 5 boş, 6 kademe, 7 yağ (yalnızca saat başı), 8 MW, 9 OG.
     */
    fun boxes(r: Reading, hourly: Boolean, kademe: String, yag: String): List<String> {
        val zero = number(r.mw) == 0.0
        val neg = if (zero) "0" else "-" + r.mw
        return listOf(r.yg, "0", neg, "0", r.mw, "", if (hourly) kademe else "", if (hourly) yag else "", r.mw, r.og)
    }

    /** Botun çalıştığı periyodun dilimi; gece yarısı YTBS'de "24:00" (önceki günün son dilimi). */
    fun slot(t: LocalDateTime): String {
        val m = t.minute / 15 * 15
        return if (t.hour == 0 && m == 0) "24:00" else "%02d:%02d".format(t.hour, m)
    }

    /** Dilim saat başı mı ("01:00", "24:00")? Kademe ve yağ yalnızca bu dilimlerde girilir. */
    fun hourly(slot: String): Boolean = slot.endsWith(":00")

    /** Sayısal eşitlik: site 0 -> 0,00 gibi biçimleyebilir. */
    fun same(a: String, b: String): Boolean {
        if (b.isBlank()) return a.isBlank()
        val x = number(a); val y = number(b)
        return x != null && y != null && kotlin.math.abs(x - y) < 1e-9
    }
}
