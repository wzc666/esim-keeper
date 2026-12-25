package io.github.wzc666.esimkeeper.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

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

    @Test
    fun `篡改版本号不能解密`() {
        val blob = BackupCodec.encrypt("secret", "correct-horse".toCharArray())
        assertThrows(BackupCodec.BackupException::class.java) {
            BackupCodec.decrypt(blob.replaceFirst("EK2", "EK1"), "correct-horse".toCharArray())
        }
        assertThrows(BackupCodec.BackupException::class.java) {
            BackupCodec.decrypt(blob.replaceFirst("EK2", "EK9"), "correct-horse".toCharArray())
        }
    }

    @Test
    fun `口令错误抛备份异常`() {
        val blob = BackupCodec.encrypt("secret", "correct-horse".toCharArray())
        assertThrows(BackupCodec.BackupException::class.java) {
            BackupCodec.decrypt(blob, "wrong-pass".toCharArray())
        }
    }

    @Test
    fun `篡改或非备份文本拒绝`() {
        assertThrows(BackupCodec.BackupException::class.java) {
            BackupCodec.decrypt("EK1|xx|yy|zz", "whatever".toCharArray())
        }
        assertThrows(BackupCodec.BackupException::class.java) {
            BackupCodec.decrypt("不是备份文件", "whatever".toCharArray())
        }
    }
}
