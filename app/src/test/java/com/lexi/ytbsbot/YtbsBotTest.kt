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

    @Test fun ekranYazisindanDegerler() {
        val ekran = "SCADA\n189FES\n159,65 kV\n40,9 A\n11,1 MW\n0,0 MVAr\nV : 32,20 kV\nI : 197,0 A\n???? kV\n???? A\n17.12.2026 15:18:50\n205%"
        val s = com.lexi.ytbsbot.ocr.Reader.parse(ekran)
        assertEquals("159,65", s.yg); assertEquals("32,20", s.og); assertEquals("11,1", s.mw); assertTrue(s.complete)
        // Nokta ile okunursa virgüle çevrilir; birim bitişik olabilir
        val n = com.lexi.ytbsbot.ocr.Reader.parse("160.06kV 10.3 MW 32.28 kV")
        assertEquals("160,06", n.yg); assertEquals("32,28", n.og); assertEquals("10,3", n.mw)
    }

    @Test fun belirsizYaDaEksikOkumaBosKalir() {
        // İki farklı OG adayı: tahmin etme
        val s = com.lexi.ytbsbot.ocr.Reader.parse("159,65 kV 11,1 MW 32,20 kV 31,90 kV")
        assertEquals("159,65", s.yg); assertNull(s.og); assertFalse(s.complete)
        // MVAr MW sayılmaz, aralık dışı kV alınmaz
        val e = com.lexi.ytbsbot.ocr.Reader.parse("0,0 MVAr 400,0 kV 197,0 A")
        assertNull(e.yg); assertNull(e.og); assertNull(e.mw)
    }

    @Test fun aniDegisimSupheli() {
        val R = { yg: String, og: String -> com.lexi.ytbsbot.ytbs.Reading(yg, og, "10,0") }
        val A = com.lexi.ytbsbot.ytbs.Auto
        assertFalse(A.suspicious(null, R("159,13", "32,12")))            // ilk okuma
        assertFalse(A.suspicious(R("159,13", "32,12"), R("160,60", "32,90")))
        assertTrue(A.suspicious(R("159,13", "32,12"), R("150,13", "32,12"))) // rakam yanlış okunmuş olabilir
        assertTrue(A.suspicious(R("159,13", "32,12"), R("159,13", "30,90")))
        assertTrue(A.agrees(R("157,00", "32,10"), R("157,40", "32,30")))
        assertFalse(A.agrees(R("157,00", "32,10"), R("158,00", "32,10")))
    }

    @Test fun sutunHalindeTaninanYaziSatiraDizilir() {
        val W = { t: String, x: Int, y: Int -> com.lexi.ytbsbot.ocr.Word(t, x, y, y + 20) }
        // Tanıyıcı önce sayıları, sonra birimleri verdi; uzaktaki OG kutusu başka hizada
        val words = listOf(W("159,07", 60, 680), W("40,7", 80, 712), W("11,0", 80, 740), W("-0,1", 85, 770),
            W("kV", 125, 682), W("A", 125, 713), W("MW", 122, 741), W("MVAr", 122, 771), W("32,17", 1020, 418), W("kV", 1070, 420))
        val text = com.lexi.ytbsbot.ocr.Reader.layout(words)
        assertTrue(text.contains("159,07 kV")); assertTrue(text.contains("11,0 MW"))
        val s = com.lexi.ytbsbot.ocr.Reader.parse(text)
        assertEquals("159,07", s.yg); assertEquals("32,17", s.og); assertEquals("11,0", s.mw)
        // Boşluklu okuma da kabul
        assertEquals("159,07", com.lexi.ytbsbot.ocr.Reader.parse("159, 07 k V").yg)
    }

    @Test fun ikiOkumaBirlestirilir() {
        val S = { yg: String?, og: String?, mw: String? -> com.lexi.ytbsbot.ocr.Scan(yg, og, mw, "") }
        val R = com.lexi.ytbsbot.ocr.Reader
        // Biri eksik okudu: diğeri tamamlar
        assertTrue(R.combine(S("159,07", null, "11,0"), S("159,07", "32,17", "11,0")).complete)
        // Çelişki: değer alınmaz
        val c = R.combine(S("158,07", "32,17", "11,0"), S("159,07", "32,17", "11,0"))
        assertNull(c.yg); assertEquals("32,17", c.og); assertTrue(c.seen.contains("çelişkili"))
        // Ayıklanmış görüntü yoksa düz okuma geçerli
        assertEquals("159,07", R.combine(S("159,07", "32,17", "11,0"), null).yg)
    }

    @Test fun gunlukSatiriDosyayaYazilipOkunur() {
        val L = com.lexi.ytbsbot.ytbs.LogLine
        val l = com.lexi.ytbsbot.ytbs.LogLine("14:00:12", "14:00 kaydedildi\tve doğrulandı", com.lexi.ytbsbot.ytbs.LogLine.Kind.OK, "17.12")
        val back = L.decode(l.encode())!!
        assertEquals("17.12", back.day); assertEquals("14:00:12", back.time)
        assertEquals(com.lexi.ytbsbot.ytbs.LogLine.Kind.OK, back.kind); assertEquals("14:00 kaydedildi ve doğrulandı", back.text)
        assertNull(L.decode("bozuk satır")); assertNull(L.decode("17.12\t14:00\tYOK\tx"))
    }

    @Test fun surumSayfasiYonlendirmesindenKod() {
        assertEquals(12, Updater.codeFromLocation("https://github.com/x/y/releases/tag/build-12"))
        assertNull(Updater.codeFromLocation("https://github.com/x/y/releases")); assertNull(Updater.codeFromLocation(null))
        assertEquals("internet bağlantısı yok", Updater.reason(java.net.UnknownHostException("api.github.com")))
    }

    @Test fun ceyrekHesabi() {
        val A = com.lexi.ytbsbot.ytbs.Auto
        val t = java.time.LocalDateTime.of(2026, 12, 17, 18, 44, 59)
        assertEquals(java.time.LocalDateTime.of(2026, 12, 17, 18, 30), A.quarter(t))
        assertEquals(java.time.LocalDateTime.of(2026, 12, 18, 0, 0), A.quarter(java.time.LocalDateTime.of(2026, 12, 18, 0, 2, 10)))
    }

    @Test fun gunlukUygulamaKapaninAcilincaKalir() {
        val E = com.lexi.ytbsbot.ytbs.Entry
        val dir = java.nio.file.Files.createTempDirectory("gunluk").toFile()
        E.attach(dir)
        E.note("18:30 kaydedildi ve tabloda doğrulandı.", com.lexi.ytbsbot.ytbs.LogLine.Kind.OK)
        E.note("18:45 atlandı: okunamadı", com.lexi.ytbsbot.ytbs.LogLine.Kind.ERROR)
        E.attach(dir) // uygulama yeniden açıldı
        assertEquals(2, E.log.size)
        assertEquals("18:45 atlandı: okunamadı", E.log[0].text) // en yeni üstte
        assertEquals(com.lexi.ytbsbot.ytbs.LogLine.Kind.OK, E.log[1].kind)
        E.clear(); E.attach(dir)
        assertEquals(0, E.log.size)
    }

    @Test fun ekrandakiBaskaYazilarDegerSanilmaz() {
        val R = com.lexi.ytbsbot.ocr.Reader
        // Tüm ekran paylaşılınca YTBS tablosunun başlığı ve kendi panelimiz de karede olur
        val ekran = "159,07 kV\n11,0 MW\n32,17 kV\nYG kV %98 OG kV %32 MW %86\n154 B-1 SAPLAMA NOKTASI TR-A 33 kV NİZİP OSB TR-A"
        val s = R.parse(ekran)
        assertEquals("159,07", s.yg); assertEquals("32,17", s.og); assertEquals("11,0", s.mw)
        // SCADA değeri okunamadıysa başlıktaki "33 kV" onun yerine geçmez
        assertNull(R.parse("159,07 kV 11,0 MW 33 kV NİZİP OSB").og)
        assertNull(R.parse("%32 MW").mw)
    }

    @Test fun laptopAdresiVeBulmaYaniti() {
        val L = com.lexi.ytbsbot.ocr.Laptop
        assertEquals("http://192.168.1.20:8765", L.base(" 192.168.1.20 "))
        assertEquals("http://192.168.1.20:9000", L.base("http://192.168.1.20:9000/"))
        val f = L.parseFound("YTBS-EKRAN 8765 SCADA-LAPTOP", "192.168.1.20")!!
        assertEquals("192.168.1.20", f.host); assertEquals("SCADA-LAPTOP", f.name)
        assertEquals("192.168.1.20:9000", L.parseFound("YTBS-EKRAN 9000 X", "192.168.1.20")!!.host)
        assertNull(L.parseFound("BASKA 8765 X", "192.168.1.20")); assertNull(L.parseFound("YTBS-EKRAN", "1.2.3.4"))
    }

    @Test fun bildirimMetni() {
        val S = com.lexi.ytbsbot.ytbs.BotService
        val r = com.lexi.ytbsbot.ytbs.Reading("161,29", "32,63", "9,8")
        val t = java.time.LocalDateTime.of(2026, 12, 17, 22, 52, 10)
        assertEquals("Sıradaki giriş 23:00", S.status(null, t))
        assertEquals("Son 22:45 kaydedildi · Sıradaki 23:00", S.status(com.lexi.ytbsbot.ytbs.Entry.Last("22:45", r, com.lexi.ytbsbot.ytbs.Result.Saved("22:45")), t))
        assertEquals("Son 22:45 test edildi · Sıradaki 23:00", S.status(com.lexi.ytbsbot.ytbs.Entry.Last("22:45", r, com.lexi.ytbsbot.ytbs.Result.Tested("22:45")), t))
        assertEquals("Son 22:45 girilemedi · Sıradaki 23:00", S.status(com.lexi.ytbsbot.ytbs.Entry.Last("22:45", r, com.lexi.ytbsbot.ytbs.Result.Failed("x")), t))
        // Gece yarısından önce sıradaki dilim 24:00 diye yazılır (YTBS'deki gibi)
        assertEquals("Sıradaki giriş " + com.lexi.ytbsbot.ytbs.Values.slot(java.time.LocalDateTime.of(2026, 12, 18, 0, 0)), S.status(null, java.time.LocalDateTime.of(2026, 12, 17, 23, 50)))
    }

    @Test fun saatBasiDilimi() {
        val V = com.lexi.ytbsbot.ytbs.Values
        assertTrue(V.hourly("01:00")); assertTrue(V.hourly("24:00"))
        assertFalse(V.hourly("00:45")); assertFalse(V.hourly("13:15"))
    }

    @Test fun kullanicilarKodlanir() {
        val A = com.lexi.ytbsbot.data.Accounts
        val list = listOf(com.lexi.ytbsbot.data.Account("Yusuf", "kullanici1", "a\tb c\"ç!"), com.lexi.ytbsbot.data.Account("İkinci", "k2", ""))
        assertEquals(list, A.decode(A.encode(list)))
        assertTrue(A.decode("").isEmpty()); assertTrue(A.decode("bozuk satır").isEmpty())
        assertFalse(A.encode(list).contains("kullanici1")) // dosyada düz yazı olarak görünmez (ayrıca şifrelenir)
    }

    @Test fun degerKagidi() {
        val S = com.lexi.ytbsbot.ytbs.Sheets
        val t = java.time.LocalDateTime.of(2026, 12, 19, 0, 0, 5)
        assertEquals(java.time.LocalDate.of(2026, 12, 18) to "24:00", S.place(t))
        assertEquals(java.time.LocalDate.of(2026, 12, 19) to "13:00", S.place(t.withHour(13)))
        val sh = com.lexi.ytbsbot.ytbs.Sheet(java.time.LocalDate.of(2026, 12, 19),
            mapOf("01:00" to com.lexi.ytbsbot.ytbs.SheetRow("159,27", "8,2", "20", "32", "32,18", "6")), "AÇIK", listOf("Yusuf", "", "İhsan"))
        assertEquals(sh, S.decode(sh.day, S.encode(sh)))
        assertEquals(Triple("160,11", "157,96", "159,04"), S.stats(listOf("160,11", "", "157,96"), 2))
        assertEquals(Triple("", "", ""), S.stats(listOf("", ""), 1))
    }

    @Test fun havaVeExcel() {
        val now = java.time.LocalDateTime.of(2026, 12, 19, 1, 30)
        val json = """{"hourly":{"time":["2026-12-18T23:00","2026-12-19T00:00","2026-12-19T01:00","2026-12-19T02:00"],
            "temperature_2m":[5.4,4.6,3.5,3.0],"weather_code":[0,2,61,3]}}"""
        val w = com.lexi.ytbsbot.ytbs.Weather.parse(json, now)
        val d18 = java.time.LocalDate.of(2026, 12, 18); val d19 = java.time.LocalDate.of(2026, 12, 19)
        assertEquals(5 to "AÇIK", w[d18 to "23:00"]); assertEquals(5 to "PARÇALI BULUTLU", w[d18 to "24:00"])
        assertEquals(4 to "YAĞMURLU", w[d19 to "01:00"]); assertNull(w[d19 to "02:00"]) // henüz gelmemiş saat
        val S = com.lexi.ytbsbot.ytbs.Sheets
        val base = com.lexi.ytbsbot.ytbs.Sheet(d18, mapOf("23:00" to com.lexi.ytbsbot.ytbs.SheetRow(sic = "7")), "")
        val n = S.applyWeather(base, w)
        assertEquals("7", n.row("23:00").sic); assertEquals("5", n.row("24:00").sic); assertEquals("PARÇALI BULUTLU", n.hava)
        assertEquals("PARÇALI BULUTLU", S.applyWeather(base.copy(hava = "AÇIK"), w).hava) // hava hep günün son saatinden

        val tpl = java.io.File("src/main/assets/deger-sablonu.xlsx")
        val sh = base.copy(day = d19, rows = mapOf("01:00" to com.lexi.ytbsbot.ytbs.SheetRow("159,27", "8,2", "20", "32", "32,18", "4")), hava = "AÇIK", names = listOf("Yusuf & Co", "", ""))
        val out = com.lexi.ytbsbot.ytbs.SheetExcel.bytes(tpl.inputStream(), sh)
        val xml = java.util.zip.ZipInputStream(out.inputStream()).use { z -> generateSequence { z.nextEntry }.first { it.name == "xl/worksheets/sheet1.xml" }; String(z.readBytes()) }
        assertTrue(xml.contains("""<c r="G7" s="27" t="n"><v>159.27</v></c>"""))
        assertTrue(xml.contains("""<c r="D7" s="26" t="n"><v>4</v></c>"""))
        assertTrue(xml.contains("""<c r="J7" s="28" t="n"><v>0</v></c>"""))
        assertTrue(xml.contains("<t>HAVA → AÇIK</t>")); assertTrue(xml.contains("<t>Yusuf &amp; Co</t>"))
        assertTrue(xml.contains("""<c r="W2" s="10" t="n"><v>46375</v></c>""")) // 19.12.2026
    }

    @Test fun sitedenKagida() {
        val S = com.lexi.ytbsbot.ytbs.Sheets
        val base = com.lexi.ytbsbot.ytbs.Sheet(java.time.LocalDate.of(2026, 12, 18), mapOf("21:00" to com.lexi.ytbsbot.ytbs.SheetRow(yg = "160,00", sic = "6")))
        val rows = listOf(
            listOf("21:00", "158,92", "0,00", "-8,40", "0,00", "8,40", "", "20", "32", "8,40", "32,07"),
            listOf("22:00", "158,23", "0,00", "-8,20", "0,00", "8,20", "", "", "", "8,20", "31,99"),
            listOf("bozuk"))
        val n = S.mergeSite(base, rows)
        assertEquals("160,00", n.row("21:00").yg)  // kağıtta elle düzeltilen kalır
        assertEquals("8,40", n.row("21:00").mw); assertEquals("20", n.row("21:00").kademe); assertEquals("6", n.row("21:00").sic)
        assertEquals("", n.row("22:00").kademe)    // sitede boş: boş kalır
        assertEquals("31,99", n.row("22:00").og)
    }

    @Test fun gununDilimleri() {
        val T = com.lexi.ytbsbot.ytbs.Today
        assertEquals("00:15", T.slotName(1)); assertEquals("11:45", T.slotName(47)); assertEquals("24:00", T.slotName(96))
        val d = java.time.LocalDate.of(2026, 12, 25)
        val t = d.atTime(14, 7)
        assertEquals(56, T.due(t))                     // 14:00 dahil 56 dilim geçti
        assertEquals(55, T.due(d.atTime(14, 2)))       // 14:00'a 4 dk pay
        T.update(d, (1..56).map(T::slotName).toSet() - "11:45")
        assertEquals(listOf("11:45"), T.missing(t))
        T.mark(d.atTime(11, 45))
        assertTrue(T.missing(t).isEmpty())
        assertEquals(d to "24:00", T.place(d.plusDays(1).atTime(0, 3)))
        assertEquals(d.plusDays(1).atStartOfDay(), T.timeOf(d, "24:00"))
        assertEquals(d.atTime(11, 45), T.timeOf(d, "11:45"))
        T.update(d.minusDays(1), emptySet())
        assertTrue(T.missing(t).isEmpty())             // tablo başka günün: eksik sayılmaz
    }

    @Test fun negativeMwEnteredPositive() {
        assertEquals("8,1", com.lexi.ytbsbot.ytbs.Values.positive("-8,1"))
        assertEquals("8,1", com.lexi.ytbsbot.ytbs.Values.positive(" - 8,1"))
        assertEquals("8,1", com.lexi.ytbsbot.ytbs.Values.positive("8,1"))
        assertNull(com.lexi.ytbsbot.ytbs.Values.check(com.lexi.ytbsbot.ytbs.Reading("160,5", "33,2", "-8,1")))
    }
}
