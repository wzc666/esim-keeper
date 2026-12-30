package io.github.wzc666.esimkeeper.data.backup

import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

internal actual object PlatformCrypto {
    actual fun secureRandom(size: Int): ByteArray =
        ByteArray(size).also { SecureRandom().nextBytes(it) }

    actual fun pbkdf2(passphrase: CharArray, salt: ByteArray, iterations: Int, keyBits: Int): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, iterations, keyBits)
        return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
    }

    actual fun aesGcmEncrypt(key: ByteArray, iv: ByteArray, plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return cipher.doFinal(plain)
    }

    actual fun aesGcmDecrypt(key: ByteArray, iv: ByteArray, cipher: ByteArray): ByteArray {
        val c = Cipher.getInstance("AES/GCM/NoPadding")
        c.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        return c.doFinal(cipher)
    }

    private val b64Encoder: Base64.Encoder get() = Base64.getEncoder()
    private val b64Decoder: Base64.Decoder get() = Base64.getDecoder()

    actual fun base64Encode(bytes: ByteArray): String = b64Encoder.encodeToString(bytes)

    actual fun base64Decode(text: String): ByteArray = b64Decoder.decode(text)
}
