package com.music.hellomusic.platform

/**
 * Redacts cookies, Bearer/OAuth tokens, and sensitive session identifiers
 * before any error, crash, or diagnostic string is written to logs or shareable copy-logs.
 */
object SensitiveLogRedactor {
    private val bearerRegex = Regex("""(?i)(Authorization\s*:\s*Bearer\s+|Bearer\s+)[A-Za-z0-9._\-~+/]+=*""")
    private val cookieHeaderRegex = Regex("""(?i)(Cookie\s*:\s*)[^\r\n]+""")
    private val secretKeyValueRegex = Regex(
        """(?i)\b(SAPISID|APISID|HSID|SSID|SID|__Secure-3PAPISID|__Secure-1PAPISID|sp_dc|access_token|refresh_token|client_secret|token)\s*([=:])\s*([^&\s;,"']+)""",
    )

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var out = bearerRegex.replace(input) { "${it.groupValues[1]}[REDACTED]" }
        out = cookieHeaderRegex.replace(out) { "${it.groupValues[1]}[REDACTED]" }
        out = secretKeyValueRegex.replace(out) { "${it.groupValues[1]}${it.groupValues[2]}[REDACTED]" }
        return out
    }
}
