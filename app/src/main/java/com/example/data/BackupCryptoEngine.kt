package com.example.data

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

enum class BackupEnvelopeType {
    ENCRYPTED_APP_KEY,
    ENCRYPTED_PASSWORD,
    LEGACY_ZIP,
    INVALID
}

enum class BackupImportMode {
    MERGE,
    REPLACE
}

sealed interface BackupDecryptResult {
    data class Success(val plainZipBytes: ByteArray, val envelopeType: BackupEnvelopeType) : BackupDecryptResult
    data object WrongPassword : BackupDecryptResult
    data object InvalidOrCorrupted : BackupDecryptResult
}

/**
 * Provides genuine AES-256-GCM authenticated encryption & PBKDF2-HMAC-SHA256 key derivation
 * for MY EXP portable `.myexp` backup vaults, with clean detection for password-protected vs
 * app-key-encrypted vaults and full backward compatibility with legacy `.zip` files.
 */
object BackupCryptoEngine {

    private val MAGIC_HEADER = "MYEXP_VAULT1".toByteArray(Charsets.US_ASCII)
    private const val ZIP_LOCAL_HEADER_0: Byte = 0x50 // 'P'
    private const val ZIP_LOCAL_HEADER_1: Byte = 0x4B // 'K'
    private const val FLAG_APP_KEY: Byte = 0x00
    private const val FLAG_CUSTOM_PASSWORD: Byte = 0x01
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 12_000
    private const val KEY_BITS = 256

    // Fixed application-scoped secret pepper combined with random 128-bit per-export salt
    private const val APP_VAULT_PEPPER = "myexp::vault::aes256::k9fQ#7xLm!28ZrP"

    private val secureRandom = SecureRandom()

    fun inspectEnvelope(rawBytes: ByteArray): BackupEnvelopeType {
        if (rawBytes.size >= MAGIC_HEADER.size + 1 + SALT_BYTES + IV_BYTES + 16 &&
            rawBytes.copyOfRange(0, MAGIC_HEADER.size).contentEquals(MAGIC_HEADER)
        ) {
            return when (rawBytes[MAGIC_HEADER.size]) {
                FLAG_CUSTOM_PASSWORD -> BackupEnvelopeType.ENCRYPTED_PASSWORD
                FLAG_APP_KEY -> BackupEnvelopeType.ENCRYPTED_APP_KEY
                else -> BackupEnvelopeType.INVALID
            }
        }
        if (rawBytes.size >= 4 &&
            rawBytes[0] == ZIP_LOCAL_HEADER_0 &&
            rawBytes[1] == ZIP_LOCAL_HEADER_1
        ) {
            return BackupEnvelopeType.LEGACY_ZIP
        }
        return BackupEnvelopeType.INVALID
    }

    fun encrypt(
        plainZipBytes: ByteArray,
        customPassword: String = ""
    ): ByteArray {
        val trimmedPass = customPassword.trim()
        val useCustomPass = trimmedPass.isNotEmpty()
        val flag = if (useCustomPass) FLAG_CUSTOM_PASSWORD else FLAG_APP_KEY

        val salt = ByteArray(SALT_BYTES).also(secureRandom::nextBytes)
        val iv = ByteArray(IV_BYTES).also(secureRandom::nextBytes)
        val secretKey = deriveAesKey(
            secret = if (useCustomPass) trimmedPass else APP_VAULT_PEPPER,
            salt = salt
        )

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        // Authenticate envelope header & flag so bit-flipping any header byte fails decryption
        cipher.updateAAD(MAGIC_HEADER)
        cipher.updateAAD(byteArrayOf(flag))
        val cipherBytes = cipher.doFinal(plainZipBytes)

        val out = ByteArray(MAGIC_HEADER.size + 1 + SALT_BYTES + IV_BYTES + cipherBytes.size)
        var offset = 0
        System.arraycopy(MAGIC_HEADER, 0, out, offset, MAGIC_HEADER.size)
        offset += MAGIC_HEADER.size
        out[offset++] = flag
        System.arraycopy(salt, 0, out, offset, SALT_BYTES)
        offset += SALT_BYTES
        System.arraycopy(iv, 0, out, offset, IV_BYTES)
        offset += IV_BYTES
        System.arraycopy(cipherBytes, 0, out, offset, cipherBytes.size)
        return out
    }

    fun decrypt(
        rawBytes: ByteArray,
        customPassword: String = ""
    ): BackupDecryptResult {
        val type = inspectEnvelope(rawBytes)
        if (type == BackupEnvelopeType.LEGACY_ZIP) {
            return BackupDecryptResult.Success(rawBytes, BackupEnvelopeType.LEGACY_ZIP)
        }
        if (type == BackupEnvelopeType.INVALID) {
            return BackupDecryptResult.InvalidOrCorrupted
        }

        val headerLen = MAGIC_HEADER.size + 1 + SALT_BYTES + IV_BYTES
        if (rawBytes.size <= headerLen) return BackupDecryptResult.InvalidOrCorrupted

        val flag = rawBytes[MAGIC_HEADER.size]
        val saltStart = MAGIC_HEADER.size + 1
        val ivStart = saltStart + SALT_BYTES
        val cipherStart = ivStart + IV_BYTES

        val salt = rawBytes.copyOfRange(saltStart, ivStart)
        val iv = rawBytes.copyOfRange(ivStart, cipherStart)
        val cipherBytes = rawBytes.copyOfRange(cipherStart, rawBytes.size)

        val secretInput = when (type) {
            BackupEnvelopeType.ENCRYPTED_PASSWORD -> {
                val pass = customPassword.trim()
                if (pass.isEmpty()) return BackupDecryptResult.WrongPassword
                pass
            }
            BackupEnvelopeType.ENCRYPTED_APP_KEY -> APP_VAULT_PEPPER
            else -> return BackupDecryptResult.InvalidOrCorrupted
        }

        return try {
            val key = deriveAesKey(secretInput, salt)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(MAGIC_HEADER)
            cipher.updateAAD(byteArrayOf(flag))
            val plain = cipher.doFinal(cipherBytes)
            BackupDecryptResult.Success(plain, type)
        } catch (_: AEADBadTagException) {
            if (type == BackupEnvelopeType.ENCRYPTED_PASSWORD) {
                BackupDecryptResult.WrongPassword
            } else {
                BackupDecryptResult.InvalidOrCorrupted
            }
        } catch (_: Exception) {
            BackupDecryptResult.InvalidOrCorrupted
        }
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun deriveAesKey(secret: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(
            secret.toCharArray(),
            salt,
            PBKDF2_ITERATIONS,
            KEY_BITS
        )
        return try {
            val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            val keyBytes = factory.generateSecret(spec).encoded
            SecretKeySpec(keyBytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
