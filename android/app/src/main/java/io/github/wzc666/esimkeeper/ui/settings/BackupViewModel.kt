package io.github.wzc666.esimkeeper.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.wzc666.esimkeeper.data.backup.BackupCodec
import io.github.wzc666.esimkeeper.data.backup.BackupImportException
import io.github.wzc666.esimkeeper.data.backup.BackupImportMode
import io.github.wzc666.esimkeeper.data.backup.BackupImportPreview
import io.github.wzc666.esimkeeper.data.backup.BackupImportResult
import io.github.wzc666.esimkeeper.data.backup.BackupRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

/** 备份导出/导入（N18）：口令加密文本，SAF 落盘由 UI 层负责 */
@HiltViewModel
class BackupViewModel @Inject constructor(
    private val repo: BackupRepository,
) : ViewModel() {

    fun isSyncConfigured(): Boolean = repo.isSyncConfigured()

    /** 生成加密备份文本；口令要求 ≥[BackupCodec.MIN_PASSPHRASE_LENGTH] 位 */
    fun export(passphrase: String, onDone: (String?) -> Unit) {
        if (passphrase.length < BackupCodec.MIN_PASSPHRASE_LENGTH) {
            onDone(null)
            return
        }
        viewModelScope.launch {
            val blob = try {
                val json = repo.export()
                withContext(Dispatchers.Default) { BackupCodec.encrypt(json, passphrase.toCharArray()) }
            } catch (e: Exception) {
                null
            }
            onDone(blob)
        }
    }

    /** 先解密校验口令，再计算导入预览（不写入）；失败返回错误文案 */
    fun preview(
        blob: String,
        passphrase: String,
        mode: BackupImportMode,
        onDone: (BackupImportPreview?, String?) -> Unit,
    ) {
        viewModelScope.launch {
            val (preview, error) = try {
                val json = withContext(Dispatchers.Default) {
                    BackupCodec.decrypt(blob, passphrase.toCharArray())
                }
                repo.preview(json, mode) to null
            } catch (e: BackupCodec.BackupException) {
                null to "口令错误或文件损坏"
            } catch (e: BackupImportException) {
                null to (e.message ?: "导入失败")
            } catch (e: Exception) {
                null to "导入失败"
            }
            onDone(preview, error)
        }
    }

    /** 执行导入（解密 → 解析 → 拉取 → 事务写入 → 触发同步） */
    fun import(
        blob: String,
        passphrase: String,
        mode: BackupImportMode,
        onDone: (BackupImportResult?, String?) -> Unit,
    ) {
        viewModelScope.launch {
            val (result, error) = try {
                val json = withContext(Dispatchers.Default) {
                    BackupCodec.decrypt(blob, passphrase.toCharArray())
                }
                repo.import(json, mode) to null
            } catch (e: BackupCodec.BackupException) {
                null to "口令错误或文件损坏"
            } catch (e: BackupImportException) {
                null to (e.message ?: "导入失败，已回滚")
            } catch (e: Exception) {
                null to "导入失败，已回滚"
            }
            onDone(result, error)
        }
    }
}
