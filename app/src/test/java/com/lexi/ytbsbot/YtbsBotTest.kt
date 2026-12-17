package com.lexi.ytbsbot

import com.lexi.ytbsbot.update.Updater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YtbsBotTest {
    private fun release(tag: String, apk: Boolean = true, draft: Boolean = false) = """
        {"tag_name":"$tag","name":"YTBS Bot 0.1.7","body":"- Yeni ayarlar\n- Düzeltmeler","draft":$draft,"prerelease":false,
         "assets":[${if (apk) """{"name":"ytbsbot-7.apk","browser_download_url":"https://github.com/x/ytbsbot-7.apk","size":1234}""" else ""}]}
    """.trimIndent()

    @Test fun yeniSurumBulunur() {
        val i = Updater.parseRelease(release("build-7"), installedCode = 5)!!
        assertEquals(7, i.code); assertEquals("0.1.7", i.name); assertEquals(1234L, i.size)
        assertTrue(i.notes.startsWith("- Yeni ayarlar"))
    }

    @Test fun eskiVeyaEksikSurumAtlanir() {
        assertNull(Updater.parseRelease(release("build-7"), installedCode = 7))
        assertNull(Updater.parseRelease(release("build-9", apk = false), installedCode = 1))
        assertNull(Updater.parseRelease(release("build-9", draft = true), installedCode = 1))
        assertNull(Updater.parseRelease(release("v1.0"), installedCode = 1))
    }

    @Test fun degerler() {
        val r = com.lexi.ytbsbot.ytbs.Reading("161,28", "32,44", "7,9")
        assertNull(com.lexi.ytbsbot.ytbs.Values.check(r))
        assertEquals(listOf("161,28", "0", "-7,9", "0", "7,9", "", "5", "48", "7,9", "32,44"),
            com.lexi.ytbsbot.ytbs.Values.boxes(r, hourly = true, kademe = "5", yag = "48"))
        assertEquals("", com.lexi.ytbsbot.ytbs.Values.boxes(r, hourly = false, kademe = "5", yag = "48")[6])
        assertEquals("0", com.lexi.ytbsbot.ytbs.Values.boxes(r.copy(mw = "0"), false, "", "")[2])
        assertEquals("161,5", com.lexi.ytbsbot.ytbs.Values.normalize(" 161.5 "))
        assertNull(com.lexi.ytbsbot.ytbs.Values.normalize("16a"))
        assertTrue(com.lexi.ytbsbot.ytbs.Values.check(r.copy(yg = "90"))!!.startsWith("YG"))
        assertTrue(com.lexi.ytbsbot.ytbs.Values.same("0,00", "0") && !com.lexi.ytbsbot.ytbs.Values.same("", "1"))
    }

    @Test fun dilim() {
        val d = java.time.LocalDate.of(2026, 12, 17)
        assertEquals("14:15", com.lexi.ytbsbot.ytbs.Values.slot(d.atTime(14, 29)))
        assertEquals("24:00", com.lexi.ytbsbot.ytbs.Values.slot(d.atTime(0, 5)))
        assertEquals("00:15", com.lexi.ytbsbot.ytbs.Values.slot(d.atTime(0, 15)))
    }
}
