package com.obfusc8.app

/**
 * Thin JNI boundary to the Rust redaction engine.
 * The native library is packaged per Android ABI by the CI native-build step.
 */
internal object NativeRedactor {
    init {
        System.loadLibrary("obfusc8_core")
    }

    @JvmStatic
    external fun redactTextNative(
        source: String,
        redactEmails: Boolean,
        redactPhones: Boolean
    ): String
}
