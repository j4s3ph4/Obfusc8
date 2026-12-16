package com.obfusc8.app

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Local recovery vault for user-authorized restoration of an untouched original.
 * The PIN is combined with a non-exportable Android Keystore HMAC key before
 * deriving an AES-256 key. No network or backup path is used.
 */
internal object RecoveryVault {
    private const val KEY_ALIAS = "obfusc8.recovery.v1"
    private const val PREFS = "recovery_vault_throttle"
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 5 * 60 * 1000L
    private const val MAX_ITEM_BYTES = 50 * 1024 * 1024
    private const val HEADER_BYTES = 8 + 16 + 12
    private const val TAG_BYTES = 16
    private const val AAD = "Obfusc8-Recovery-v1"
    private val random = SecureRandom()

    fun store(context: Context, id: String, plaintext: ByteArray, pin: CharArray) {
        var salt: ByteArray? = null
        var iv: ByteArray? = null
        var encrypted: ByteArray? = null
        var output: ByteArray? = null
        var temporary: File? = null
        try {
            validateId(id)
            validatePin(pin)
            require(plaintext.isNotEmpty() && plaintext.size <= MAX_ITEM_BYTES) {
                "Original exceeds 50 MiB"
            }
            val directory = vaultDirectory(context)
            val target = File(directory, "$id.obf")
            check(!target.exists()) { "Vault item already exists" }

            salt = ByteArray(16).also(random::nextBytes)
            iv = ByteArray(12).also(random::nextBytes)
            val key = deriveKey(pin, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
            encrypted = cipher.doFinal(plaintext)
            output = ByteBuffer.allocate(HEADER_BYTES + encrypted.size)
                .put("OBF8VA01".toByteArray(Charsets.US_ASCII))
                .put(salt).put(iv).put(encrypted).array()

            temporary = File.createTempFile("vault-", ".tmp", directory)
            FileOutputStream(temporary).use { stream ->
                stream.write(output)
                stream.fd.sync()
            }
            check(!target.exists() && temporary.renameTo(target)) {
                "Could not commit recovery item"
            }
            temporary = null
        } finally {
            temporary?.delete()
            output?.fill(0)
            encrypted?.fill(0)
            salt?.fill(0)
            iv?.fill(0)
            pin.fill('\u0000')
        }
    }

    fun restore(context: Context, id: String, pin: CharArray): ByteArray {
        var blob: ByteArray? = null
        var salt: ByteArray? = null
        var iv: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            validateId(id)
            validatePin(pin)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = SystemClock.elapsedRealtime()
            check(now >= prefs.getLong("locked_until", 0L)) {
                "Vault temporarily locked. Try again later."
            }

            val file = File(vaultDirectory(context), "$id.obf")
            require(file.isFile) { "Recovery item not found" }
            val fileLength = file.length()
            require(fileLength in (HEADER_BYTES + TAG_BYTES).toLong()..(HEADER_BYTES + MAX_ITEM_BYTES + TAG_BYTES).toLong()) {
                "Invalid vault item size"
            }
            blob = file.readBytes()
            require(blob.size.toLong() == fileLength) { "Recovery item changed while reading" }

            val input = ByteBuffer.wrap(blob)
            val magic = ByteArray(8).also(input::get)
            require(magic.contentEquals("OBF8VA01".toByteArray(Charsets.US_ASCII))) {
                "Unsupported vault format"
            }
            salt = ByteArray(16).also(input::get)
            iv = ByteArray(12).also(input::get)
            ciphertext = ByteArray(input.remaining()).also(input::get)

            try {
                val key = deriveKey(pin, salt)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
                val clear = cipher.doFinal(ciphertext)
                prefs.edit().remove("failures").remove("locked_until").apply()
                return clear
            } catch (badTag: AEADBadTagException) {
                val failures = prefs.getInt("failures", 0) + 1
                val editor = prefs.edit().putInt("failures", failures)
                if (failures >= MAX_ATTEMPTS) {
                    editor.putLong("locked_until", now + LOCKOUT_MS).putInt("failures", 0)
                }
                editor.apply()
                throw IllegalArgumentException("Incorrect PIN or damaged recovery item")
            }
        } finally {
            ciphertext?.fill(0)
            salt?.fill(0)
            iv?.fill(0)
            blob?.fill(0)
            pin.fill('\u0000')
        }
    }

    private fun vaultDirectory(context: Context): File =
        File(context.noBackupFilesDir, "recovery-vault").apply {
            check((exists() || mkdirs()) && isDirectory) {
                "Could not create private vault directory"
            }
        }

    private fun validateId(id: String) {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,64}"))) { "Invalid vault item ID" }
    }

    private fun validatePin(pin: CharArray) {
        require(pin.size in 6..12 && pin.all { it in '0'..'9' }) {
            "Use a 6–12 digit PIN"
        }
    }

    private fun deriveKey(pin: CharArray, salt: ByteArray): SecretKeySpec {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (!keyStore.containsAlias(KEY_ALIAS)) {
            val generator = KeyGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_HMAC_SHA256, "AndroidKeyStore"
            )
            generator.init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_SIGN)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .build()
            )
            generator.generateKey()
        }

        val hmac = Mac.getInstance("HmacSHA256")
        hmac.init(keyStore.getKey(KEY_ALIAS, null))
        hmac.update("Obfusc8-PIN-KDF-v1".toByteArray(Charsets.UTF_8))
        hmac.update(salt)

        // PINs are ASCII digits, so encode without creating an immutable String.
        val pinBytes = ByteArray(pin.size) { pin[it].code.toByte() }
        var derived: ByteArray? = null
        return try {
            derived = hmac.doFinal(pinBytes)
            SecretKeySpec(derived, "AES")
        } finally {
            pinBytes.fill(0)
            derived?.fill(0)
        }
    }
}
