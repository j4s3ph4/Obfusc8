package com.obfusc8.app

object TextRedactor {
    private val email = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val phone = Regex("(?<!\\w)(?:\\+?\\d[\\d .()\\-]{6,}\\d)(?!\\w)")

    fun redact(source: String, emails: Boolean, phones: Boolean): String {
        var result = source
        if (emails) result = email.replace(result, "[EMAIL REDACTED]")
        if (phones) result = phone.replace(result, "[PHONE REDACTED]")
        return result
    }
}
