package com.lexi.ytbsbot.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** YTBS giriş bilgisi: görünen ad, kullanıcı adı, şifre. */
data class Account(val name: String, val user: String, val pass: String)

/**
 * Kayıtlı YTBS kullanıcıları. Yalnızca bu cihazda, şifreli dosyada durur: anahtar Android'in güvenli
 * anahtar deposundadır (uygulama dışına çıkarılamaz); dosya yedeklenmez, depoya ya da internete gitmez.
 */
object Accounts {
    private const val ALIAS = "ytbs-hesaplar"
    private const val FILE = "hesaplar.bin"
    /** Liste değişince artar: açık ekranlar yeniden okusun. */
    var version by androidx.compose.runtime.mutableIntStateOf(0); private set

    /** Her satır bir kullanıcı; alanlar Base64 (şifrede her karakter olabilir). */
    internal fun encode(list: List<Account>): String = list.joinToString("\n") { a ->
        listOf(a.name, a.user, a.pass).joinToString("\t") { Base64.getEncoder().encodeToString(it.toByteArray()) }
    }

    internal fun decode(text: String): List<Account> = text.lines().mapNotNull { line ->
        val p = line.split('\t')
        if (p.size != 3) return@mapNotNull null
        runCatching { p.map { String(Base64.getDecoder().decode(it)) } }.getOrNull()?.let { Account(it[0], it[1], it[2]) }
    }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build())
        }.generateKey()
    }

    fun load(ctx: Context): List<Account> = runCatching {
        val data = File(ctx.filesDir, FILE).takeIf { it.exists() }?.readBytes() ?: return emptyList()
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, 12)) }
        decode(String(c.doFinal(data, 12, data.size - 12)))
    }.getOrDefault(emptyList())

    /** Listeyi şifreleyip kaydeder; kaydedilemezse false. */
    fun save(ctx: Context, list: List<Account>): Boolean = runCatching {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        File(ctx.filesDir, FILE).writeBytes(c.iv + c.doFinal(encode(list).toByteArray()))
        version++
        true
    }.getOrDefault(false)
}
