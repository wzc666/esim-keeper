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
        if (trimmed.isEmpty()) return false
        if (trimmed.any { it.isWhitespace() || it.isISOControl() }) return false
        val schemeEnd = trimmed.indexOf("://")
        if (schemeEnd <= 0) return false
        val scheme = trimmed.substring(0, schemeEnd).lowercase()
        if (scheme != "http" && scheme != "https") return false
        val rest = trimmed.substring(schemeEnd + 3)
        if (rest.isEmpty()) return false
        val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' || it == '#' }
        val authority = if (authorityEnd >= 0) rest.substring(0, authorityEnd) else rest
        if (authority.isEmpty()) return false
        val hostPort = authority.substringAfterLast('@')
        if (hostPort.isEmpty()) return false

        if (hostPort.startsWith("[")) {
            val close = hostPort.indexOf(']')
            if (close <= 1) return false
            val host = hostPort.substring(1, close)
            if (!isValidIpv6(host)) return false
            val after = hostPort.substring(close + 1)
            return when {
                after.isEmpty() -> true
                after.startsWith(":") -> isValidPortOrEmpty(after.substring(1))
                else -> false
            }
        }

        val colon = hostPort.indexOf(':')
        if (colon >= 0) {
            val host = hostPort.substring(0, colon)
            val port = hostPort.substring(colon + 1)
            if (host.contains(':')) return false
            return isValidHost(host) && isValidPortOrEmpty(port)
        }
        return isValidHost(hostPort)
    }

    fun problem(baseUrl: String, token: String): SyncConfigProblem? {
        val t = token.trim()
        if (t.isEmpty()) return SyncConfigProblem(TOKEN_MISSING)
        if (!isTokenValid(t)) return SyncConfigProblem(TOKEN_INVALID)
        if (baseUrl.isBlank()) return SyncConfigProblem(BASE_URL_MISSING)
        if (!isHttpUrl(baseUrl)) return SyncConfigProblem(URL_INVALID)
        return null
    }

    private fun isValidPortOrEmpty(port: String): Boolean {
        if (port.isEmpty()) return true
        if (port.length > 5 || !port.all { it in '0'..'9' }) return false
        val value = port.toIntOrNull() ?: return false
        return value in 1..65535
    }

    private fun isValidHost(host: String): Boolean {
        if (host.isEmpty() || host.length > 253) return false
        if (host.startsWith('.') || host.contains("..")) return false
        val check = host.removeSuffix(".")
        if (check.isEmpty()) return false
        return check.split('.').all { label ->
            label.isNotEmpty() && label.all { ch ->
                ch.isLetterOrDigit() || ch == '-' || ch == '_'
            }
        }
    }

    private fun isValidIpv4(part: String): Boolean {
        val octets = part.split('.')
        if (octets.size != 4) return false
        return octets.all { octet ->
            octet.isNotEmpty() && octet.length <= 3 && octet.all { it in '0'..'9' } &&
                (octet.toIntOrNull() ?: -1) in 0..255
        }
    }

    private fun isValidIpv6(host: String): Boolean {
        if (!host.contains(':')) return false
        val doubleColon = host.indexOf("::")
        val compressed = doubleColon >= 0
        if (compressed && host.indexOf("::", doubleColon + 2) >= 0) return false
        val sections = if (compressed) host.split("::") else listOf(host)
        if (sections.size > 2) return false
        var groups = 0
        for ((sectionIndex, section) in sections.withIndex()) {
            if (section.isEmpty()) continue
            val parts = section.split(':')
            for ((partIndex, part) in parts.withIndex()) {
                if (part.isEmpty()) return false
                val isLastPart = sectionIndex == sections.lastIndex && partIndex == parts.lastIndex
                if (part.contains('.')) {
                    if (!isLastPart || !isValidIpv4(part)) return false
                    groups += 2
                } else {
                    if (part.length > 4) return false
                    if (!part.all { it in '0'..'9' || it.lowercaseChar() in 'a'..'f' }) return false
                    groups += 1
                }
            }
        }
        return if (compressed) groups < 8 else groups == 8
    }
}

/** 同步配置（SharedPreferences 持久；Token 用户粘贴） */
data class SyncConfig(val baseUrl: String, val token: String) {
    val problem: SyncConfigProblem? get() = SyncValidation.problem(baseUrl, token)

    /** 是否已填写（Token 与地址非空）；格式合法性见 [problem] */
    val ready: Boolean get() = token.isNotBlank() && baseUrl.isNotBlank()
}
