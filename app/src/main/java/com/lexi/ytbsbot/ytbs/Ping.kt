package com.lexi.ytbsbot.ytbs

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

/** Gecikme: sunucuya bağlantı kurma süresi, ms. Ulaşılamazsa null. */
object Ping {
    const val GOOGLE = "8.8.8.8"
    const val YTBS = "ytbs.teias.gov.tr"
    suspend fun measure(host: String, timeoutMs: Int = 3000): Long? = withContext(Dispatchers.IO) {
        runCatching {
            val adr = InetSocketAddress(host, 443) // ad çözümleme süreye dahil değil
            Socket().use { s ->
                val t0 = System.nanoTime()
                s.connect(adr, timeoutMs)
                (System.nanoTime() - t0) / 1_000_000
            }
        }.getOrNull()
    }
}
