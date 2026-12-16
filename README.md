# Obfusc8

**Obfusc8** is a local-first privacy and redaction project by f4lkN Studios, built around an Android application and a Rust processing core.

> **Status: early development.** The current release is a text-redaction prototype, not a complete media-sanitization or anonymity product.

## Implemented today

- Android application shell using Kotlin and Jetpack Compose.
- On-device text preview for email addresses and phone-like sequences.
- Standalone Rust text-redaction library.
- Rust unit tests and Android/Rust CI workflows.
- Original text remains unchanged by the preview operation.

## Planned development

- Image redaction primitives: bounded pixelation and opaque solid-fill operations on decoded RGBA buffers.
- Redaction presets: Basic and Enhanced use pixelation; Strong and Maximum use opaque fill. Pixelation is not secure removal, and presets are visual treatments rather than security certifications.
- Redaction categories: Text and Image have processing primitives; Audio, Video, and Metadata are planned and currently unsupported.
- Audio redaction: mute or replace selected ranges and remove supported metadata.
- Video redaction: track and redact selected regions across frames, mute ranges, and sanitize supported metadata.
- Safe export pipeline with output re-open, verification, and clear warnings.
- Encrypted local vault, biometric/PIN app lock, and batch workflows.
- Shared processing contracts and cross-platform Rust bindings.

Planned features are not available until implemented and tested.

## Build Android

Requirements: Android Studio, JDK 17, Android SDK 35.

1. Open the repository in Android Studio.
2. Allow Gradle sync to complete.
3. Run the app configuration on a device or emulator.

## Test Rust core

Requirements: stable Rust and Cargo.

    cd rust-core
    cargo test

## Security and privacy

- Processing is intended to remain on-device. The current starter contains no upload or analytics implementation.
- Text matching is heuristic and can miss unusual formats or redact legitimate content. Inspect every result.
- A preview is not a secure redaction. Never share the original source when sensitive information must be removed.
- Do not rely on a visual overlay, crop, blur layer, or annotation as irreversible redaction. A secure export must remove the underlying content and be independently checked.
- Image file decoding/import, metadata removal, flattening, export, and saved-output verification are not yet implemented. Audio, video, and metadata redaction are also unsupported.
- The project does not claim to provide anonymity, forensic resistance, or guaranteed detection.

See SECURITY.md for vulnerability reporting guidance.

## License

GPL-3.0-only. See LICENSE.
