package io.github.wzc666.esimkeeper.platform

/** 导出文件结果：仅完整写入并关闭成功才算 Success；用户取消不算失败。 */
sealed interface FileSaveOutcome {
    data object Success : FileSaveOutcome
    data object Cancelled : FileSaveOutcome
    data class Failure(val message: String? = null) : FileSaveOutcome
}

/** 导入文件结果：读取完整并关闭成功才算 Success；用户取消不算失败。 */
sealed interface FilePickOutcome {
    data class Success(val text: String) : FilePickOutcome
    data object Cancelled : FilePickOutcome
    data class Failure(val message: String? = null) : FilePickOutcome
}

/**
 * 文件读写的统一结果判定（平台无关，便于单元测试）：
 * - selected=false：用户取消，不调用 action；
 * - action 返回 false/null：流为 null/无法打开；
 * - action 抛出异常（含写入/关闭异常）：失败。
 */
object FileTransfer {
    fun write(selected: Boolean, write: () -> Boolean): FileSaveOutcome {
        if (!selected) return FileSaveOutcome.Cancelled
        return try {
            if (write()) FileSaveOutcome.Success else FileSaveOutcome.Failure()
        } catch (e: Exception) {
            FileSaveOutcome.Failure(e.message)
        }
    }

    fun read(selected: Boolean, read: () -> String?): FilePickOutcome {
        if (!selected) return FilePickOutcome.Cancelled
        return try {
            val text = read()
            if (text != null) FilePickOutcome.Success(text) else FilePickOutcome.Failure()
        } catch (e: Exception) {
            FilePickOutcome.Failure(e.message)
        }
    }
}
