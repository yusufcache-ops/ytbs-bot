package com.lexi.ytbsbot.ytbs

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Günün çeyrekleri: YTBS tablosunda hangi dilimler girilmiş (sayfa her yüklendiğinde okunur).
 * Ana ekrandaki 96'lık halka, "Bugünkü giriş" sayacı ve "Eksiği tamamla" buradan beslenir.
 */
object Today {
    /** Tablonun günü ve dolu dilimleri ("00:15" … "24:00"). */
    var date by mutableStateOf<LocalDate?>(null); private set
    var filled by mutableStateOf<Set<String>>(emptySet()); private set

    /** Günün 96 dilimi: 1 → "00:15", 96 → "24:00". */
    fun slotName(i: Int): String = if (i == 96) "24:00" else "%02d:%02d".format(i * 15 / 60, i * 15 % 60)

    fun update(d: LocalDate, slots: Set<String>) { date = d; filled = slots }

    /** Bot bir dilimi girdi: tablo yeniden okunana kadar dolu say. */
    fun mark(t: LocalDateTime) {
        val (d, s) = place(t)
        if (date == d) filled = filled + s else { date = d; filled = setOf(s) }
    }

    /** Dilimin günü ve adı: 00:00 önceki günün 24:00'ı. */
    fun place(t: LocalDateTime): Pair<LocalDate, String> = if (t.hour == 0 && t.minute < 15) t.toLocalDate().minusDays(1) to "24:00" else t.toLocalDate() to Values.slot(t)

    /** O ana kadar süresi geçmiş dilim sayısı (girişe [grace] dakika pay bırakılır). */
    fun due(now: LocalDateTime, grace: Long = 4): Int {
        val t = now.minusMinutes(grace)
        val (d, _) = place(t)
        val mins = if (d != t.toLocalDate()) 24 * 60 else t.hour * 60 + t.minute
        return (mins / 15).coerceIn(0, 96)
    }

    /** Bugün (sayfadaki gün) için süresi geçmiş ama tabloda olmayan dilimler, yeniden eskiye. Tablo okunmadıysa boş. */
    fun missing(now: LocalDateTime): List<String> {
        val (d, _) = place(now.minusMinutes(4))
        if (date != d) return emptyList()
        return (due(now) downTo 1).map(::slotName).filter { it !in filled }
    }

    /** Dilimin saat olarak karşılığı ("24:00" → ertesi gün 00:00). */
    fun timeOf(d: LocalDate, slot: String): LocalDateTime =
        if (slot == "24:00") d.plusDays(1).atStartOfDay() else d.atTime(slot.substringBefore(':').toInt(), slot.substringAfter(':').toInt())
}
