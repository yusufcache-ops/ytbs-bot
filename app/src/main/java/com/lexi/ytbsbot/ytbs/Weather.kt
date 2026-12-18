package com.lexi.ytbsbot.ytbs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime

/** Nizip'in saatlik sıcaklığı ve hava durumu (Open-Meteo, anahtarsız; PC botundakiyle aynı kaynak). */
object Weather {
    private const val URL_ = "https://api.open-meteo.com/v1/forecast?latitude=37.01&longitude=37.79&hourly=temperature_2m,weather_code" +
        "&past_days=1&forecast_days=1&timezone=Europe%2FIstanbul"

    /** WMO kodu -> kağıttaki ifade (PC botundaki gibi). */
    fun text(code: Int?): String? = when (code) {
        null -> null
        0 -> "AÇIK"; 1 -> "AZ BULUTLU"; 2 -> "PARÇALI BULUTLU"; 3 -> "KAPALI"
        45, 48 -> "SİSLİ"
        51, 53, 55, 56, 57 -> "ÇİSELEMELİ"
        61, 63, 65, 66, 67 -> "YAĞMURLU"
        71, 73, 75, 77, 85, 86 -> "KARLI"
        80, 81, 82 -> "SAĞANAK YAĞIŞLI"
        95, 96, 99 -> "GÖK GÜRÜLTÜLÜ"
        else -> null
    }
    val TEXTS = setOf("AÇIK", "AZ BULUTLU", "PARÇALI BULUTLU", "KAPALI", "SİSLİ", "ÇİSELEMELİ", "YAĞMURLU", "KARLI", "SAĞANAK YAĞIŞLI", "GÖK GÜRÜLTÜLÜ")

    /** Yanıtı çözer: (gün, "HH:00") -> (sıcaklık, hava). Yalnızca [now] öncesi saatler; 00:00 önceki günün 24:00'ı. */
    fun parse(json: String, now: LocalDateTime): Map<Pair<LocalDate, String>, Pair<Int, String?>> {
        val h = JSONObject(json).getJSONObject("hourly")
        val t = h.getJSONArray("time"); val s = h.getJSONArray("temperature_2m"); val c = h.optJSONArray("weather_code")
        val out = LinkedHashMap<Pair<LocalDate, String>, Pair<Int, String?>>()
        for (i in 0 until t.length()) {
            val at = LocalDateTime.parse(t.getString(i))
            if (at.isAfter(now) || s.isNull(i)) continue
            out[Sheets.place(at)] = Math.round(s.getDouble(i)).toInt() to text(c?.takeUnless { it.isNull(i) }?.getInt(i))
        }
        return out
    }

    /** Son 24 saatin değerleri; alınamazsa sebebiyle hata (giriş aksamaz). */
    suspend fun fetch(): kotlin.Result<Map<Pair<LocalDate, String>, Pair<Int, String?>>> = withContext(Dispatchers.IO) {
        runCatching {
            val c = (URL(URL_).openConnection() as HttpURLConnection).apply { connectTimeout = 8000; readTimeout = 10000; setRequestProperty("User-Agent", "ytbs-bot") }
            try {
                if (c.responseCode != 200) error("HTTP ${c.responseCode}")
                parse(c.inputStream.bufferedReader().readText(), LocalDateTime.now())
            } finally { c.disconnect() }
        }
    }
}
