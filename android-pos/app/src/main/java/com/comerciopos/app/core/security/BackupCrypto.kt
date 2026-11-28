package com.comerciopos.app.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Cifrado autenticado AES-256-GCM con derivación PBKDF2WithHmacSHA256
 * para respaldos completos protegidos por contraseña.
 */
object BackupCrypto {

    private val MAGIC_HEADER = byteArrayOf('C'.code.toByte(), 'P'.code.toByte(), 'O'.code.toByte(), 'S'.code.toByte(), 1)
    private const val SALT_SIZE = 16
    private const val IV_SIZE = 12
    private const val TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 100_000

    fun encrypt(plainBytes: ByteArray, password: CharArray): ByteArray {
        val random = SecureRandom()
        val salt = ByteArray(SALT_SIZE).also { random.nextBytes(it) }
        val iv = ByteArray(IV_SIZE).also { random.nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val cipherBytes = cipher.doFinal(plainBytes)

        return ByteArray(MAGIC_HEADER.size + SALT_SIZE + IV_SIZE + cipherBytes.size).apply {
            var offset = 0
            System.arraycopy(MAGIC_HEADER, 0, this, offset, MAGIC_HEADER.size)
            offset += MAGIC_HEADER.size
            System.arraycopy(salt, 0, this, offset, SALT_SIZE)
            offset += SALT_SIZE
            System.arraycopy(iv, 0, this, offset, IV_SIZE)
            offset += IV_SIZE
            System.arraycopy(cipherBytes, 0, this, offset, cipherBytes.size)
        }
    }

    fun decrypt(encryptedBytes: ByteArray, password: CharArray): ByteArray {
        val minLength = MAGIC_HEADER.size + SALT_SIZE + IV_SIZE + 16
        require(encryptedBytes.size >= minLength) { "Archivo de respaldo cifrado inválido o incompleto" }
        val header = encryptedBytes.copyOfRange(0, MAGIC_HEADER.size)
        require(header.contentEquals(MAGIC_HEADER)) { "Formato de cifrado no reconocido" }

        var offset = MAGIC_HEADER.size
        val salt = encryptedBytes.copyOfRange(offset, offset + SALT_SIZE)
        offset += SALT_SIZE
        val iv = encryptedBytes.copyOfRange(offset, offset + IV_SIZE)
        offset += IV_SIZE
        val cipherBytes = encryptedBytes.copyOfRange(offset, encryptedBytes.size)

        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(cipherBytes)
    }

    fun isEncryptedBackup(bytes: ByteArray): Boolean {
        return bytes.size >= MAGIC_HEADER.size &&
            bytes.copyOfRange(0, MAGIC_HEADER.size).contentEquals(MAGIC_HEADER)
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    private fun deriveKey(password: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password, salt, PBKDF2_ITERATIONS, 256)
        return try {
            val encoded = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            SecretKeySpec(encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }
}
