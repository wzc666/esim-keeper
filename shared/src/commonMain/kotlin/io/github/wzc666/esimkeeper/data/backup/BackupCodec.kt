package io.github.wzc666.esimkeeper.data.backup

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
        val salt = PlatformCrypto.secureRandom(16)
        val iv = PlatformCrypto.secureRandom(12)
        val key = PlatformCrypto.pbkdf2(passphrase, salt, ITERATIONS_BY_MAGIC.getValue(MAGIC), KEY_BITS)
        val ct = PlatformCrypto.aesGcmEncrypt(key, iv, plain.encodeToByteArray())
        return listOf(
            MAGIC,
            PlatformCrypto.base64Encode(salt),
            PlatformCrypto.base64Encode(iv),
            PlatformCrypto.base64Encode(ct),
        ).joinToString("|")
    }

    fun decrypt(blob: String, passphrase: CharArray): String {
        val parts = blob.trim().split("|")
        val iterations = ITERATIONS_BY_MAGIC[parts[0]]
        if (parts.size != 4 || iterations == null) throw BackupException("不是有效的备份文件")
        return try {
            val salt = PlatformCrypto.base64Decode(parts[1])
            val iv = PlatformCrypto.base64Decode(parts[2])
            val key = PlatformCrypto.pbkdf2(passphrase, salt, iterations, KEY_BITS)
            val plain = PlatformCrypto.aesGcmDecrypt(key, iv, PlatformCrypto.base64Decode(parts[3]))
            plain.decodeToString()
        } catch (e: Exception) {
            throw BackupException("口令错误或文件损坏")
        }
    }
}

/** 平台密码学原语；Android 使用 JCA，iOS/Web 后续各自 actual。 */
internal expect object PlatformCrypto {
    fun secureRandom(size: Int): ByteArray
    fun pbkdf2(passphrase: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray
    fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray
    fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, cipher: ByteArray): ByteArray
    fun base64Encode(bytes: ByteArray): String
    fun base64Decode(text: String): ByteArray
}
