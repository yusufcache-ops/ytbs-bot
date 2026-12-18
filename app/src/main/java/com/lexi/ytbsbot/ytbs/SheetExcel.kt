package com.lexi.ytbsbot.ytbs

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Değer kağıdını Excel olarak yazar: PC botunun kağıt şablonu (assets/deger-sablonu.xlsx, ytbs_excel.py ile üretildi)
 * açılır, yalnızca değer hücreleri doldurulur. Özet satırları şablondaki formüllerle Excel açılınca hesaplanır.
 */
object SheetExcel {
    // Şablondaki hücre sütunları (ytbs_excel.DUZEN); veri satırları 7 (01:00) … 30 (24:00)
    private val COL = mapOf("sic" to "D", "yg" to "G", "mw" to "S", "kademe" to "V", "yag" to "Y", "og" to "AE")
    private const val FIRST_ROW = 7

    /** Hücre değerleri: "D7" -> 6 (sayı) ya da metin. */
    fun cells(s: Sheet): Map<String, Any> {
        val m = LinkedHashMap<String, Any>()
        fun put(ref: String, v: String) { if (v.isBlank()) return; m[ref] = Values.number(v) ?: v }
        Sheet.HOURS.forEachIndexed { i, h ->
            val r = FIRST_ROW + i; val x = s.row(h)
            put("${COL["sic"]}$r", x.sic); put("${COL["yg"]}$r", x.yg); put("${COL["mw"]}$r", x.mw)
            put("${COL["kademe"]}$r", x.kademe); put("${COL["yag"]}$r", x.yag); put("${COL["og"]}$r", x.og)
            if (x.yg.isNotBlank()) m["J$r"] = 0   // 154 B-1 Mvar
            if (x.mw.isNotBlank()) m["P$r"] = 0   // TR-A Mvar
        }
        m["W1"] = if (s.hava.isBlank()) "HAVA →" else "HAVA → ${s.hava}"
        m["W2"] = ChronoUnit.DAYS.between(java.time.LocalDate.of(1899, 12, 30), s.day) // Excel tarih sayısı
        listOf("A39", "L39", "W39").forEachIndexed { i, ref -> if (s.names[i].isNotBlank()) m[ref] = s.names[i] }
        return m
    }

    private fun esc(t: String) = t.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Sayfa XML'inde hücreleri yazar; stil (s) korunur. */
    fun fill(xml: String, cells: Map<String, Any>): String {
        var out = xml
        for ((ref, v) in cells) {
            val re = Regex("""<c r="$ref"( s="\d+")?[^>]*?(/>|>.*?</c>)""")
            val style = re.find(out)?.groupValues?.get(1) ?: continue
            val cell = when (v) {
                is Number -> "<c r=\"$ref\"$style t=\"n\"><v>${v.toString().removeSuffix(".0")}</v></c>"
                else -> "<c r=\"$ref\"$style t=\"inlineStr\"><is><t>${esc(v.toString())}</t></is></c>"
            }
            out = re.replaceFirst(out, Regex.escapeReplacement(cell))
        }
        return out
    }

    /** Şablonu okuyup doldurulmuş Excel'i [out]'a yazar. */
    fun write(template: InputStream, s: Sheet, out: OutputStream) {
        val c = cells(s)
        ZipInputStream(template).use { zin ->
            ZipOutputStream(out).use { zout ->
                while (true) {
                    val e = zin.nextEntry ?: break
                    val bytes = zin.readBytes()
                    zout.putNextEntry(ZipEntry(e.name))
                    zout.write(if (e.name == "xl/worksheets/sheet1.xml") fill(String(bytes, Charsets.UTF_8), c).toByteArray(Charsets.UTF_8) else bytes)
                    zout.closeEntry()
                }
            }
        }
    }

    fun bytes(template: InputStream, s: Sheet): ByteArray = ByteArrayOutputStream().also { write(template, s, it) }.toByteArray()
}
