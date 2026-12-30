package io.github.wzc666.esimkeeper.data.backup

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

/** JVM 直测：PBKDF2/AES-GCM 均为 JDK 标准算法 */
class BackupCodecTest {

    @Test
    fun `加密解密往返一致`() {
        val plain = """{"v":1,"records":[{"table":"cards","row":{"id":"c1","name":"测试卡"}}]}"""
        val blob = BackupCodec.encrypt(plain, "口令123456".toCharArray())
        assertTrue(blob.startsWith("EK2|"))
        assertEquals(plain, BackupCodec.decrypt(blob, "口令123456".toCharArray()))
    }

    /** 旧版 App 导出的 EK1（12 万次迭代、6 位口令）必须仍可导入；密文由 Node crypto 独立生成 */
    @Test
    fun `旧版 EK1 备份仍可解密`() {
        val blob = "EK1|AQEBAQEBAQEBAQEBAQEBAQ==|AgICAgICAgICAgIC|QkCDesAVuPT3PBTM86PMf/WNET9Iyr7pJWCnb+z15+ZGtYKm"
        assertEquals("""{"v":2,"records":[]}""", BackupCodec.decrypt(blob, "old123".toCharArray()))
    }

    /** 旧版 App 生成的 EK2（60 万次迭代、AES-256-GCM，Node crypto 独立生成）必须可解密 */
    @Test
    fun `旧版 EK2 备份仍可解密`() {
        val blob = "EK2|AQIDBAUGBwgJCgsMDQ4PEA==|AQIDBAUGBwgJCgsM|ycn8K7tv+pe00f3qCLuUzEYHVwksrtJPQSluelmBZDXn82iFFUidN065DYB4GjydVZHMM7ZUmRbijD8lk5BnU+9UiydKFxlLXXLllgPEenxJaenXQas7CIkLKr+P+aDFxF+/k1z2z+6R10a8KBLEGpbiKA=="
        val plain = BackupCodec.decrypt(blob, "old-pass-1234".toCharArray())
        assertTrue(plain.contains("\"id\":\"old-card\""))
        assertTrue(plain.contains("旧备份卡"))
    }

    @Test
    fun `篡改版本号不能解密`() {
        val blob = BackupCodec.encrypt("secret", "correct-horse".toCharArray())
        assertFailsWith<BackupCodec.BackupException> {
            BackupCodec.decrypt(blob.replaceFirst("EK2", "EK1"), "correct-horse".toCharArray())
        }
        assertFailsWith<BackupCodec.BackupException> {
            BackupCodec.decrypt(blob.replaceFirst("EK2", "EK9"), "correct-horse".toCharArray())
        }
    }

    @Test
    fun `口令错误抛备份异常`() {
        val blob = BackupCodec.encrypt("secret", "correct-horse".toCharArray())
        assertFailsWith<BackupCodec.BackupException> {
            BackupCodec.decrypt(blob, "wrong-pass".toCharArray())
        }
    }

    @Test
    fun `篡改或非备份文本拒绝`() {
        assertFailsWith<BackupCodec.BackupException> {
            BackupCodec.decrypt("EK1|xx|yy|zz", "whatever".toCharArray())
        }
        assertFailsWith<BackupCodec.BackupException> {
            BackupCodec.decrypt("不是备份文件", "whatever".toCharArray())
        }
    }
}
