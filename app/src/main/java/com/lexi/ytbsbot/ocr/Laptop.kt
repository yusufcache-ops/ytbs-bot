package com.lexi.ytbsbot.ocr

import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.graphics.BitmapFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.URL

/**
 * SCADA laptopundaki "YTBS Ekran" programına aynı ağdan bağlanır ve ekran görüntüsünü alır.
 * Görüntü sıkıştırılmamış geldiği için okuma sağlamdır; tablette ekran paylaşımı gerekmez.
 */
object Laptop {
    const val PORT = 8765
    private const val FIND_PORT = 8766
    private const val FIND_ASK = "YTBS-BUL"
    private const val FIND_SAY = "YTBS-EKRAN"

    data class Found(val host: String, val name: String)

    /** Son bağlantı denemesinin sonucu (ana ekrandaki "Laptop bağlı / koptu"); null: henüz denenmedi. */
    var ok by androidx.compose.runtime.mutableStateOf<Boolean?>(null)
    /** Son başarılı okumanın saati ("14:03"). */
    var lastOkAt by androidx.compose.runtime.mutableStateOf("")
    private fun <T> note(r: Result<T>): Result<T> {
        ok = r.isSuccess
        if (r.isSuccess) lastOkAt = java.time.LocalTime.now().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
        return r
    }

    /** "192.168.1.20" ya da "192.168.1.20:8765" -> temel adres. */
    fun base(host: String): String {
        val h = host.trim().removePrefix("http://").trimEnd('/')
        return "http://" + if (h.contains(':')) h else "$h:$PORT"
    }

    /** "YTBS-EKRAN 8765 LAPTOP-ADI" yanıtından adres çıkarır; başka yanıt null. */
    fun parseFound(reply: String, from: String): Found? {
        val p = reply.trim().split(' ', limit = 3)
        if (p.size < 2 || p[0] != FIND_SAY) return null
        val port = p[1].toIntOrNull() ?: return null
        return Found(if (port == PORT) from else "$from:$port", p.getOrNull(2) ?: from)
    }

    private fun explain(e: Exception): String = when (e) {
        is SocketTimeoutException, is java.net.ConnectException, is java.net.NoRouteToHostException, is java.net.UnknownHostException ->
            "laptopa ulaşılamadı (program açık mı, aynı Wi-Fi'de mi?)"
        else -> "laptop bağlantı hatası: ${e.message?.take(60) ?: e.javaClass.simpleName}"
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply { connectTimeout = 4000; readTimeout = 8000; useCaches = false }

    /** Laptopun o anki ekran görüntüsü. Hata olursa sebebi mesajda. */
    suspend fun fetch(host: String, key: String): Result<Bitmap> = note(fetchRaw(host, key))
    private suspend fun fetchRaw(host: String, key: String): Result<Bitmap> = withContext(Dispatchers.IO) {
        var c: HttpURLConnection? = null
        try {
            c = open("${base(host)}/ekran.png?k=${java.net.URLEncoder.encode(key.trim(), "UTF-8")}")
            when (val code = c.responseCode) {
                200 -> c.inputStream.use { BitmapFactory.decodeStream(it) }?.let { Result.success(it) }
                    ?: Result.failure(Exception("laptoptan gelen görüntü açılamadı"))
                403 -> Result.failure(Exception("laptop anahtarı yanlış"))
                else -> Result.failure(Exception("laptop programı hata verdi (HTTP $code)"))
            }
        } catch (e: Exception) { Result.failure(Exception(explain(e))) }
        finally { c?.disconnect() } // bot günde yüzlerce kez okur: bağlantılar açık kalıp birikmesin
    }

    /** Bağlantıyı dener: laptopun adı ya da hata. */
    suspend fun check(host: String, key: String): Result<String> = note(checkRaw(host, key))
    private suspend fun checkRaw(host: String, key: String): Result<String> = withContext(Dispatchers.IO) {
        try {
            val c = open("${base(host)}/durum?k=${java.net.URLEncoder.encode(key.trim(), "UTF-8")}")
            when (val code = c.responseCode) {
                200 -> Result.success(org.json.JSONObject(c.inputStream.bufferedReader().readText()).optString("ad", "laptop"))
                403 -> Result.failure(Exception("anahtar yanlış"))
                else -> Result.failure(Exception("laptop programı hata verdi (HTTP $code)"))
            }
        } catch (e: Exception) { Result.failure(Exception(explain(e))) }
    }

    /** Aynı ağda çalışan laptop programlarını arar (yaklaşık 2 saniye). */
    suspend fun find(): List<Found> = withContext(Dispatchers.IO) {
        val out = linkedMapOf<String, Found>()
        runCatching {
            DatagramSocket().use { s ->
                s.broadcast = true
                s.soTimeout = 700
                val ask = FIND_ASK.toByteArray()
                val buf = ByteArray(128)
                repeat(3) {
                    runCatching { s.send(DatagramPacket(ask, ask.size, InetAddress.getByName("255.255.255.255"), FIND_PORT)) }
                    runCatching {
                        while (true) {
                            val p = DatagramPacket(buf, buf.size)
                            s.receive(p)
                            parseFound(String(p.data, 0, p.length), p.address.hostAddress ?: continue)?.let { out[it.host] = it }
                        }
                    }
                }
            }
        }
        out.values.toList()
    }
}
