package io.github.wzc666.esimkeeper.platform

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * 保存文件选择/读写状态，挂在 Application 依赖图上：
 * Activity 在系统文件选择器期间被旋转或“不保留活动”重建时，待写内容与结果仍保留，
 * 新 Activity 收到结果后仍能完整写入并把结果交给恢复后的设置页。
 */
class AndroidFileTransfer(private val contentResolver: ContentResolver) {

    private var pendingExport: String? = null

    var saveOutcome: FileSaveOutcome? by mutableStateOf(null)
        private set
    var pickOutcome: FilePickOutcome? by mutableStateOf(null)
        private set

    fun beginExport(content: String) {
        pendingExport = content
        saveOutcome = null
    }

    fun clearSaveOutcome() {
        saveOutcome = null
    }

    fun clearPickOutcome() {
        pickOutcome = null
    }

    fun completeExport(uri: Uri?) {
        val content = pendingExport
        pendingExport = null
        if (uri == null) {
            saveOutcome = FileSaveOutcome.Cancelled
            return
        }
        if (content == null) {
            // 进程被杀后重建：不要再留下刚创建的空文件，并明确报告失败
            try {
                DocumentsContract.deleteDocument(contentResolver, uri)
            } catch (_: Exception) {
                // 浏览器可能已清理或提供商不支持删除，忽略清理异常
            }
            saveOutcome = FileSaveOutcome.Failure("待导出的备份内容已丢失")
            return
        }
        saveOutcome = FileTransfer.write(selected = true) {
            val stream = contentResolver.openOutputStream(uri) ?: return@write false
            stream.use { out ->
                out.write(content.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            true
        }
    }

    fun completeImport(uri: Uri?) {
        pickOutcome = FileTransfer.read(selected = uri != null) {
            val target = uri ?: return@read null
            val stream = contentResolver.openInputStream(target) ?: return@read null
            stream.use { it.readBytes().decodeToString() }
        }
    }
}
