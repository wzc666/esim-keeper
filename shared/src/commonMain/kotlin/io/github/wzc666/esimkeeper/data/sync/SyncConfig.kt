package io.github.wzc666.esimkeeper.data.sync

/** 配置校验问题（文案固定，不含 Token 内容） */
data class SyncConfigProblem(val message: String)

object SyncValidation {
    const val TOKEN_MISSING = "未配置 Token，请填写后再试"
    const val TOKEN_INVALID = "Token 含无效字符，请用英文键盘重新输入"
    const val BASE_URL_MISSING = "未配置服务地址，请填写后再试"
    const val URL_INVALID = "服务地址格式不正确"

    /** Token 只允许可见 ASCII（0x21–0x7E，已 trim） */
    fun isTokenValid(token: String): Boolean =
        token.isNotEmpty() && token.all { it.code in 0x21..0x7E }

    fun isHttpUrl(url: String): Boolean {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        val scheme = trimmed.substringBefore("://", "").lowercase()
        if (scheme != "http" && scheme != "https") return false
        val rest = trimmed.substringAfter("://")
        if (rest.isEmpty()) return false
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        val host = authority.substringAfterLast('@').substringBefore(':')
        return host.isNotEmpty()
    }

    fun problem(baseUrl: String, token: String): SyncConfigProblem? {
        val t = token.trim()
        if (t.isEmpty()) return SyncConfigProblem(TOKEN_MISSING)
        if (!isTokenValid(t)) return SyncConfigProblem(TOKEN_INVALID)
        if (baseUrl.isBlank()) return SyncConfigProblem(BASE_URL_MISSING)
        if (!isHttpUrl(baseUrl)) return SyncConfigProblem(URL_INVALID)
        return null
    }
}

/** 同步配置（SharedPreferences 持久；Token 用户粘贴） */
data class SyncConfig(val baseUrl: String, val token: String) {
    val problem: SyncConfigProblem? get() = SyncValidation.problem(baseUrl, token)

    /** 是否已填写（Token 与地址非空）；格式合法性见 [problem] */
    val ready: Boolean get() = token.isNotBlank() && baseUrl.isNotBlank()
}
