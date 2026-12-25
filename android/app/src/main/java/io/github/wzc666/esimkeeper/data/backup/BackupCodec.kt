package io.github.wzc666.esimkeeper.data.backup

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * 备份口令加密（N18）：AES-256-GCM + PBKDF2-HMAC-SHA256。
 * 线上格式 `EK2|salt|iv|ciphertext`（均 base64）；不依赖平台 Keystore，跨设备可还原。
 * 版本号决定迭代次数：EK2 = 600,000；旧版 EK1 = 120,000，只读不写。
 */
object BackupCodec {

    /** 新备份的最短口令；导入不限制，旧备份可能更短 */
    const val MIN_PASSPHRASE_LENGTH = 10

    private const val KEY_BITS = 256
    private const val MAGIC = "EK2"
    private val ITERATIONS_BY_MAGIC = mapOf("EK1" to 120_000, MAGIC to 600_000)

    class BackupException(message: String) : Exception(message)

    fun encrypt(plain: String, passphrase: CharArray): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(passphrase, salt, ITERATIONS_BY_MAGIC.getValue(MAGIC)), GCMParameterSpec(128, iv))
        val ct = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val b64 = Base64.getEncoder()
        return listOf(MAGIC, b64.encodeToString(salt), b64.encodeToString(iv), b64.encodeToString(ct))
            .joinToString("|")
    }

    fun decrypt(blob: String, passphrase: CharArray): String {
        val parts = blob.trim().split("|")
        val iterations = ITERATIONS_BY_MAGIC[parts[0]]
        if (parts.size != 4 || iterations == null) throw BackupException("不是有效的备份文件")
        val b64 = Base64.getDecoder()
        return try {
            val salt = b64.decode(parts[1])
            val iv = b64.decode(parts[2])
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt, iterations), GCMParameterSpec(128, iv))
            String(cipher.doFinal(b64.decode(parts[3])), Charsets.UTF_8)
        } catch (e: Exception) {
            throw BackupException("口令错误或文件损坏")
        }
    }

    private fun deriveKey(passphrase: CharArray, salt: ByteArray, iterations: Int): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, iterations, KEY_BITS)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
