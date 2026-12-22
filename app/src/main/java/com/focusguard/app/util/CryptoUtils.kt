package com.focusguard.app.util

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Penyimpanan lokal aman untuk kata kunci (100% di perangkat):
 * - SHA-256 untuk pencocokan exact match tanpa menyimpan teks asli.
 * - Android Keystore AES-256-GCM untuk enkripsi teks saat disimpan di Room DB
 *   sehingga pencocokan `contains` tetap bisa berjalan tanpa teks polos di file DB.
 */
object CryptoUtils {
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "focusguard_keyword_aes_key_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val IV_LENGTH = 12
    private const val ENC_PREFIX = "enc1:"

    fun sha256(input: String): String {
        val normalized = normalize(input)
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun normalize(input: String): String {
        return input.trim().lowercase().replace(Regex("\\s+"), " ")
    }

    fun encrypt(plainText: String): String {
        val normalized = normalize(plainText)
        return try {
            val key = getOrCreateKey()
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(normalized.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            ENC_PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        } catch (_: Exception) {
            // Fallback lokal bila Keystore tidak tersedia (mis. lingkungan test/OEM tertentu)
            "b64:" + Base64.encodeToString(normalized.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
        }
    }

    fun decrypt(storedValue: String): String {
        return try {
            when {
                storedValue.startsWith(ENC_PREFIX) -> {
                    val raw = Base64.decode(storedValue.removePrefix(ENC_PREFIX), Base64.NO_WRAP)
                    if (raw.size <= IV_LENGTH) return ""
                    val iv = raw.copyOfRange(0, IV_LENGTH)
                    val cipherBytes = raw.copyOfRange(IV_LENGTH, raw.size)
                    val key = getOrCreateKey()
                    val cipher = Cipher.getInstance(TRANSFORMATION)
                    cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                    String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
                }
                storedValue.startsWith("b64:") -> {
                    String(Base64.decode(storedValue.removePrefix("b64:"), Base64.NO_WRAP), Charsets.UTF_8)
                }
                else -> normalize(storedValue)
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}
