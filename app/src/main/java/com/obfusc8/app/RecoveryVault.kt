package com.obfusc8.app

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Local recovery vault for user-authorized restoration of an untouched original.
 * The PIN is combined with a non-exportable Android Keystore HMAC key before
 * deriving an AES-256 key; the PIN is never used as an AES key directly.
 */
internal object RecoveryVault {
    private const val KEY_ALIAS = "obfusc8.recovery.v1"
    private const val PREFS = "recovery_vault_throttle"
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 5 * 60 * 1000L
    private val random = SecureRandom()

    fun store(context: Context, id: String, plaintext: ByteArray, pin: CharArray) {
        validatePin(pin)
        require(id.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid vault item ID" }
        require(plaintext.isNotEmpty() && plaintext.size <= 50 * 1024 * 1024) { "Original exceeds 50 MiB" }
        val salt = ByteArray(16).also(random::nextBytes)
        val iv = ByteArray(12).also(random::nextBytes)
        val key = deriveKey(pin, salt)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD("Obfusc8-Recovery-v1".toByteArray(Charsets.UTF_8))
            val encrypted = cipher.doFinal(plaintext)
            val output = ByteBuffer.allocate(8 + salt.size + iv.size + encrypted.size)
                .put("OBF8VA01".toByteArray(Charsets.US_ASCII))
                .put(salt).put(iv).put(encrypted).array()
            val directory = File(context.noBackupFilesDir, "recovery-vault").apply { mkdirs() }
            check(directory.isDirectory) { "Could not create private vault directory" }
            val target = File(directory, "$id.obf")
            check(!target.exists()) { "Vault item already exists" }
            target.writeBytes(output)
            output.fill(0)
            encrypted.fill(0)
        } finally {
            salt.fill(0)
            iv.fill(0)
            pin.fill('\u0000')
        }
    }

    fun restore(context: Context, id: String, pin: CharArray): ByteArray {
        validatePin(pin)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val now = SystemClock.elapsedRealtime()
        val lockedUntil = prefs.getLong("locked_until", 0L)
        check(now >= lockedUntil) { "Vault temporarily locked. Try again later." }
        val file = File(File(context.noBackupFilesDir, "recovery-vault"), "$id.obf")
        require(id.matches(Regex("[A-Za-z0-9_-]{1,64}")) && file.isFile) { "Recovery item not found" }
        val blob = file.readBytes()
        try {
            require(blob.size >= 8 + 16 + 12 + 16 && blob.size <= 50 * 1024 * 1024 + 52) {
                "Invalid vault item"
            }
            val input = ByteBuffer.wrap(blob)
            val magic = ByteArray(8).also(input::get)
            require(magic.contentEquals("OBF8VA01".toByteArray(Charsets.US_ASCII))) { "Unsupported vault format" }
            val salt = ByteArray(16).also(input::get)
            val iv = ByteArray(12).also(input::get)
            val ciphertext = ByteArray(input.remaining()).also(input::get)
            try {
                val key = deriveKey(pin, salt)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD("Obfusc8-Recovery-v1".toByteArray(Charsets.UTF_8))
                val clear = cipher.doFinal(ciphertext)
                prefs.edit().remove("failures").remove("locked_until").apply()
                return clear
            } catch (failure: Exception) {
                val failures = prefs.getInt("failures", 0) + 1
                val editor = prefs.edit().putInt("failures", failures)
                if (failures >= MAX_ATTEMPTS) {
                    editor.putLong("locked_until", now + LOCKOUT_MS).putInt("failures", 0)
                }
                editor.apply()
                throw IllegalArgumentException("Incorrect PIN or damaged recovery item")
            } finally {
                salt.fill(0); iv.fill(0); ciphertext.fill(0)
            }
        } finally {
            blob.fill(0)
            pin.fill('\u0000')
        }
    }

    private fun validatePin(pin: CharArray) {
        require(pin.size in 6..12 && pin.all { it in '0'..'9' }) { "Use a 6–12 digit PIN" }
    }

    private fun deriveKey(pin: CharArray, salt: ByteArray): SecretKeySpec {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore")
            generator.init(KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_SIGN
            ).setDigests(KeyProperties.DIGEST_SHA256).build())
            generator.generateKey()
        }
        val hmac = Mac.getInstance("HmacSHA256")
        hmac.init(keyStore.getKey(KEY_ALIAS, null))
        hmac.update("Obfusc8-PIN-KDF-v1".toByteArray(Charsets.UTF_8))
        hmac.update(salt)
        val pinBytes = String(pin).toByteArray(Charsets.UTF_8)
        return try {
            SecretKeySpec(hmac.doFinal(pinBytes), "AES")
        } finally {
            pinBytes.fill(0)
        }
    }
}
