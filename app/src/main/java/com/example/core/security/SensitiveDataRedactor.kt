package com.example.core.security

/**
 * Redacts secrets, credentials, OTPs, PINs, and password values before logging,
 * exporting diagnostics, or transmitting context to external model providers.
 */
object SensitiveDataRedactor {
    private val SENSITIVE_KEY_TOKENS = listOf(
        "password", "passwd", "passcode", "pin", "otp", "totp",
        "apikey", "api_key", "secret", "token", "authorization",
        "bearer", "credential", "private_key", "cvv", "ssn", "card"
    )

    private val SECRET_VALUE_PATTERNS = listOf(
        Regex("""sk-[A-Za-z0-9_\-]{12,}"""),
        Regex("""AIza[0-9A-Za-z_\-]{20,}"""),
        Regex("""Bearer\s+[A-Za-z0-9\-._~+/]+=*""", RegexOption.IGNORE_CASE),
        Regex("""\b(?:\d{4}[\s\-]?){3}\d{4}\b"""),
    )

    fun isSensitiveKey(key: String): Boolean {
        val normalized = key.lowercase()
        return SENSITIVE_KEY_TOKENS.any { token -> normalized.contains(token) }
    }

    fun redactText(input: String): String {
        if (input.isEmpty()) return input
        var out = input
        SECRET_VALUE_PATTERNS.forEach { regex ->
            out = out.replace(regex, "[REDACTED]")
        }
        return out
    }

    fun redactMap(params: Map<String, Any?>): Map<String, Any?> = params.mapValues { (key, value) ->
        when {
            isSensitiveKey(key) -> "[REDACTED]"
            value is String -> redactText(value)
            value is Map<*, *> -> value.entries.associate { (k, v) ->
                val ks = k?.toString().orEmpty()
                ks to if (isSensitiveKey(ks)) "[REDACTED]" else redactText(v?.toString().orEmpty())
            }
            else -> value
        }
    }

    fun containsSensitiveCredentialHint(text: String): Boolean {
        val lower = text.lowercase()
        return lower.contains("one-time password") ||
            lower.contains("verification code") ||
            lower.contains("enter your pin") ||
            lower.contains("enter password") ||
            lower.contains("card number") ||
            lower.contains("cvv")
    }
}
