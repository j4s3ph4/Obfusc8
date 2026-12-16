package com.obfusc8.app

/**
 * Kotlin-facing facade. Actual pattern matching is performed by the Rust core.
 * Keep a strict input bound before crossing the JNI boundary.
 */
object TextRedactor {
    private const val MAX_TEXT_BYTES = 1_048_576

    fun redact(source: String, emails: Boolean, phones: Boolean): String {
        require(source.toByteArray(Charsets.UTF_8).size <= MAX_TEXT_BYTES) {
            "Text exceeds the 1 MiB processing limit"
        }
        if (!emails && !phones) return source
        return NativeRedactor.redactTextNative(source, emails, phones)
    }
}
