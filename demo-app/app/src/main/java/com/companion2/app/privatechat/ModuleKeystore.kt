package com.companion2.app.privatechat

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts/decrypts one file's bytes. Implementations own a key; [destroy] must make
 * existing ciphertext permanently unreadable (crypto-shred).
 */
interface VaultCodec {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(enc: ByteArray): ByteArray
    fun destroy()
}

/**
 * AES/GCM codec backed by an AndroidKeyStore key under [alias]. The key never leaves the
 * keystore; [destroy] deletes it so any ciphertext left on disk is unreadable forever.
 */
class AndroidVaultCodec(context: Context, private val alias: String) : VaultCodec {

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val body = cipher.doFinal(plain)
        // The IV is not secret; prepend it so decrypt can rebuild the cipher.
        return cipher.iv + body
    }

    override fun decrypt(enc: ByteArray): ByteArray {
        require(enc.size > IV_LEN) { "ciphertext too short" }
        val iv = enc.copyOfRange(0, IV_LEN)
        val body = enc.copyOfRange(IV_LEN, enc.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, iv))
        return cipher.doFinal(body)
    }

    override fun destroy() {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (ks.containsAlias(alias)) ks.deleteEntry(alias)
    }

    private companion object {
        const val IV_LEN = 12
    }
}

/** Per-app private directory for this app's encrypted files; excluded from backup. */
fun privateStoreDir(context: Context): File = context.noBackupFilesDir.resolve("companion2")

/** Keeps the private module's OpenRouter key on the phone only, encrypted with a keystore key. */
class KeyVault(context: Context, private val alias: String = "companion2-openrouter", private val prefix: String = "") {
    private val prefs = context.getSharedPreferences("companion2-vault", Context.MODE_PRIVATE)

    @Volatile private var cached: String? = null

    private fun secretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(alias, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return gen.generateKey()
    }

    fun set(apiKey: String?) {
        if (apiKey.isNullOrBlank()) {
            prefs.edit().remove("${prefix}key").remove("${prefix}iv").apply()
            cached = null
            return
        }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val enc = cipher.doFinal(apiKey.trim().toByteArray())
        prefs.edit()
            .putString("${prefix}key", Base64.encodeToString(enc, Base64.NO_WRAP))
            .putString("${prefix}iv", Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .apply()
        cached = apiKey.trim()
    }

    fun get(): String? {
        cached?.let { return it }
        val enc = prefs.getString("${prefix}key", null) ?: return null
        val iv = prefs.getString("${prefix}iv", null) ?: return null
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(128, Base64.decode(iv, Base64.NO_WRAP)))
            String(cipher.doFinal(Base64.decode(enc, Base64.NO_WRAP)))
        }.getOrNull()?.also { cached = it }
    }

    fun hasKey() = get() != null
}
