package com.lexi.ytbsbot.ytbs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** Değer kağıdının bir saat satırı (01:00 … 24:00). Boş alan "". */
data class SheetRow(val yg: String = "", val mw: String = "", val kademe: String = "", val yag: String = "", val og: String = "", val sic: String = "") {
    val empty get() = listOf(yg, mw, kademe, yag, og, sic).all { it.isBlank() }
}

/** Bir günün değer kağıdı: saatlik satırlar, hava, vardiya teslim isimleri (00–08, 08–16, 16–24). */
data class Sheet(val day: LocalDate, val rows: Map<String, SheetRow> = emptyMap(), val hava: String = "", val names: List<String> = listOf("", "", "")) {
    fun row(h: String) = rows[h] ?: SheetRow()
    val filled get() = HOURS.count { !row(it).empty }

    companion object { val HOURS = (1..24).map { "%02d:00".format(it) } }
}

/**
 * Günlük değer kağıtları: uygulamanın içinde, gün başına bir dosya (degerler/2026-12-19.json).
 * Bot saat başı girişini YTBS'de doğruladıkça o saatin satırını doldurur; hava, sıcaklık ve isimler elle girilir.
 */
object Sheets {
    private var dir: File? = null
    /** Kağıt değişince artar: açık ekran yeniden okusun. */
    var version by mutableIntStateOf(0); private set

    fun init(filesDir: File) { if (dir == null) dir = File(filesDir, "degerler").apply { mkdirs() } }

    /** Saat başı girişinin kağıttaki günü ve satırı: 00:00 girişi önceki günün 24:00 satırıdır. */
    fun place(t: LocalDateTime): Pair<LocalDate, String> =
        if (t.hour == 0) t.toLocalDate().minusDays(1) to "24:00" else t.toLocalDate() to "%02d:00".format(t.hour)

    private fun file(d: LocalDate) = dir?.let { File(it, "$d.json") }

    fun load(d: LocalDate): Sheet = runCatching { file(d)?.takeIf { it.exists() }?.readText()?.let { decode(d, it) } }.getOrNull() ?: Sheet(d)

    fun save(s: Sheet) { runCatching { file(s.day)?.writeText(encode(s)) }; version++ }

    /** Kaydı olan günler, yeniden eskiye. */
    fun days(): List<LocalDate> = dir?.listFiles()?.mapNotNull { runCatching { LocalDate.parse(it.name.removeSuffix(".json")) }.getOrNull() }?.sortedDescending() ?: emptyList()

    /** Botun saat başı girişini kağıda yazar. Elle girilmiş sıcaklığa dokunmaz. */
    fun record(t: LocalDateTime, r: Reading, kademe: String, yag: String) {
        val (d, h) = place(t)
        val s = load(d)
        save(s.copy(rows = s.rows + (h to s.row(h).copy(yg = r.yg, mw = r.mw, kademe = kademe, yag = yag, og = r.og))))
    }

    /**
     * Nizip'in saatlik sıcaklığını ve havasını o günün kağıdına yazar (PC botundaki gibi).
     * Elle girilmiş sıcaklığa ve elle yazılmış havaya dokunmaz. Değişiklik olduysa true.
     */
    fun applyWeather(s: Sheet, w: Map<Pair<LocalDate, String>, Pair<Int, String?>>): Sheet {
        var rows = s.rows
        var last: String? = null
        for (h in Sheet.HOURS) {
            val (temp, text) = w[s.day to h] ?: continue
            if (s.row(h).sic.isBlank()) rows = rows + (h to s.row(h).copy(sic = temp.toString()))
            if (text != null) last = text
        }
        val hava = if (last != null && (s.hava.isBlank() || s.hava in Weather.TEXTS)) last else s.hava
        return s.copy(rows = rows, hava = hava)
    }

    /** Günün kağıdına hava bilgisini çekip yazar (internet yoksa bir şey yapmaz). */
    suspend fun fillWeather(d: LocalDate) {
        val w = Weather.fetch() ?: return
        val s = load(d)
        val n = applyWeather(s, w)
        if (n != s) save(n)
    }

    internal fun encode(s: Sheet): String = JSONObject().apply {
        put("hava", s.hava)
        put("isimler", org.json.JSONArray(s.names))
        put("saatler", JSONObject().apply {
            s.rows.filterValues { !it.empty }.forEach { (h, x) ->
                put(h, JSONObject().put("yg", x.yg).put("mw", x.mw).put("kademe", x.kademe).put("yag", x.yag).put("og", x.og).put("sic", x.sic))
            }
        })
    }.toString()

    internal fun decode(d: LocalDate, text: String): Sheet {
        val o = JSONObject(text)
        val h = o.optJSONObject("saatler") ?: JSONObject()
        val rows = h.keys().asSequence().associateWith { k ->
            val x = h.getJSONObject(k)
            SheetRow(x.optString("yg"), x.optString("mw"), x.optString("kademe"), x.optString("yag"), x.optString("og"), x.optString("sic"))
        }
        val n = o.optJSONArray("isimler")
        return Sheet(d, rows, o.optString("hava"), (0 until 3).map { n?.optString(it).orEmpty() })
    }

    /** Sütunun en yüksek, en düşük, ortalaması ("" yoksa). Ortalama: [digits] basamak. */
    fun stats(values: List<String>, digits: Int): Triple<String, String, String> {
        val n = values.mapNotNull { Values.number(it) }
        if (n.isEmpty()) return Triple("", "", "")
        fun f(x: Double, k: Int) = "%.${k}f".format(java.util.Locale.ROOT, x).replace('.', ',')
        val k = values.firstOrNull { Values.number(it) != null }?.substringAfter(',', "")?.length ?: 0
        return Triple(f(n.max(), k), f(n.min(), k), f(n.average(), digits))
    }
}
