package com.obfusc8.app

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

internal enum class VaultCredentialMode { PIN, PASSPHRASE }

/**
 * Local-only recovery vault. New items use OBF8VA02 with an explicit credential
 * mode. OBF8VA01 PIN items remain readable for backward compatibility.
 */
internal object RecoveryVault {
    private const val KEY_ALIAS = "obfusc8.recovery.v1"
    private const val PREFS = "recovery_vault_throttle"
    private const val MAX_ATTEMPTS = 5
    private const val LOCKOUT_MS = 5 * 60 * 1000L
    private const val MAX_ITEM_BYTES = 50 * 1024 * 1024
    private const val V1_HEADER_BYTES = 8 + 16 + 12
    private const val V2_HEADER_BYTES = 8 + 1 + 16 + 12
    private const val TAG_BYTES = 16
    private const val V1_AAD = "Obfusc8-Recovery-v1"
    private const val V2_AAD = "Obfusc8-Recovery-v2"
    private val random = SecureRandom()

    fun store(
        context: Context,
        id: String,
        plaintext: ByteArray,
        credential: CharArray,
        mode: VaultCredentialMode
    ) {
        var salt: ByteArray? = null
        var iv: ByteArray? = null
        var encrypted: ByteArray? = null
        var output: ByteArray? = null
        var temporary: File? = null
        try {
            validateId(id)
            validateCredential(credential, mode)
            require(plaintext.isNotEmpty() && plaintext.size <= MAX_ITEM_BYTES) {
                "Original exceeds 50 MiB"
            }
            val directory = vaultDirectory(context)
            val target = File(directory, "$id.obf")
            check(!target.exists()) { "Vault item already exists" }

            salt = ByteArray(16).also(random::nextBytes)
            iv = ByteArray(12).also(random::nextBytes)
            val key = deriveKey(credential, mode, salt, "Obfusc8-Recovery-v2")
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD("$V2_AAD:${mode.name}".toByteArray(Charsets.UTF_8))
            encrypted = cipher.doFinal(plaintext)
            output = ByteBuffer.allocate(V2_HEADER_BYTES + encrypted.size)
                .put("OBF8VA02".toByteArray(Charsets.US_ASCII))
                .put(if (mode == VaultCredentialMode.PIN) 0 else 1)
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
            credential.fill('\u0000')
        }
    }

    fun restore(
        context: Context,
        id: String,
        credential: CharArray,
        mode: VaultCredentialMode
    ): ByteArray {
        var blob: ByteArray? = null
        var salt: ByteArray? = null
        var iv: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            validateId(id)
            validateCredential(credential, mode)
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val now = SystemClock.elapsedRealtime()
            check(now >= prefs.getLong("locked_until", 0L)) {
                "Vault temporarily locked. Try again later."
            }

            val file = File(vaultDirectory(context), "$id.obf")
            require(file.isFile) { "Recovery item not found" }
            val fileLength = file.length()
            require(fileLength in (V1_HEADER_BYTES + TAG_BYTES).toLong()..
                (V2_HEADER_BYTES + MAX_ITEM_BYTES + TAG_BYTES).toLong()) {
                "Invalid vault item size"
            }
            blob = file.readBytes()
            require(blob.size.toLong() == fileLength) { "Recovery item changed while reading" }

            val input = ByteBuffer.wrap(blob)
            val magic = ByteArray(8).also(input::get)
            val v1 = magic.contentEquals("OBF8VA01".toByteArray(Charsets.US_ASCII))
            val v2 = magic.contentEquals("OBF8VA02".toByteArray(Charsets.US_ASCII))
            require(v1 || v2) { "Unsupported vault format" }

            val actualMode = if (v1) {
                VaultCredentialMode.PIN
            } else {
                when (input.get().toInt() and 0xFF) {
                    0 -> VaultCredentialMode.PIN
                    1 -> VaultCredentialMode.PASSPHRASE
                    else -> error("Invalid vault credential type")
                }
            }
            require(actualMode == mode) {
                if (actualMode == VaultCredentialMode.PIN) "This item uses a PIN. Select PIN to unlock."
                else "This item uses a passphrase. Select passphrase to unlock."
            }
            validateCredential(credential, actualMode)

            salt = ByteArray(16).also(input::get)
            iv = ByteArray(12).also(input::get)
            ciphertext = ByteArray(input.remaining()).also(input::get)

            try {
                val key = if (v1) deriveLegacyPinKey(credential, salt)
                    else deriveKey(credential, actualMode, salt, "Obfusc8-Recovery-v2")
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
                cipher.updateAAD(
                    if (v1) V1_AAD.toByteArray(Charsets.UTF_8)
                    else "$V2_AAD:${actualMode.name}".toByteArray(Charsets.UTF_8)
                )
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
                throw IllegalArgumentException("Incorrect credential or damaged recovery item")
            }
        } finally {
            ciphertext?.fill(0)
            salt?.fill(0)
            iv?.fill(0)
            blob?.fill(0)
            credential.fill('\u0000')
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

    private fun validateCredential(value: CharArray, mode: VaultCredentialMode) {
        when (mode) {
            VaultCredentialMode.PIN -> require(value.size in 6..12 && value.all { it in '0'..'9' }) {
                "Use a 6–12 digit PIN"
            }
            VaultCredentialMode.PASSPHRASE -> {
                require(value.size in 16..128 && value.none { it.isISOControl() }) {
                    "Use a passphrase of 16–128 characters without control characters"
                }
                val bytes = encodePassphrase(value)
                try {
                    require(bytes.size <= 512) { "Passphrase is too long when encoded" }
                } finally {
                    bytes.fill(0)
                }
            }
        }
    }

    private fun deriveLegacyPinKey(pin: CharArray, salt: ByteArray): SecretKeySpec =
        deriveKey(pin, VaultCredentialMode.PIN, salt, "Obfusc8-PIN-KDF-v1")

    private fun deriveKey(
        credential: CharArray,
        mode: VaultCredentialMode,
        salt: ByteArray,
        domain: String
    ): SecretKeySpec {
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
        hmac.update(domain.toByteArray(Charsets.UTF_8))
        hmac.update(salt)
        val credentialBytes = if (mode == VaultCredentialMode.PIN) {
            ByteArray(credential.size) { credential[it].code.toByte() }
        } else encodePassphrase(credential)
        var derived: ByteArray? = null
        return try {
            derived = hmac.doFinal(credentialBytes)
            SecretKeySpec(derived, "AES")
        } finally {
            credentialBytes.fill(0)
            derived?.fill(0)
        }
    }

    private fun encodePassphrase(value: CharArray): ByteArray {
        val encoded = Charsets.UTF_8.newEncoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .encode(CharBuffer.wrap(value))
        return ByteArray(encoded.remaining()).also { encoded.get(it) }
            .also { if (encoded.hasArray()) encoded.array().fill(0) }
    }
}
