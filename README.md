# Obfusc8

**Obfusc8** is a local-first privacy and redaction project by f4lkN Studios, built around an Android application and a Rust processing core.

> **Status: early development.** The Android app now supports local image import, rectangular opaque redaction, fresh PNG export and saved-output verification. It is not a complete media-sanitization or anonymity product.

## Implemented

- Android application shell using Kotlin and Jetpack Compose.
- On-device text preview for email addresses and phone-like sequences.
- Image picker import using Android's document picker; no broad storage permission is requested.
- Bounded source-file reads (50 MiB maximum) and bounded image decoding (maximum 25 megapixels after sampling).
- Screenshot and non-secure display-capture blocking on the main workspace.
- Android backup/device-transfer exclusion and cleartext network traffic disabled; no Internet permission is declared.
- Weekly Dependabot checks for Gradle, Cargo, and GitHub Actions dependencies.
- Drag-to-select rectangular image redaction.
- Opaque black replacement on a newly flattened bitmap; the source bitmap is not modified.
- Fresh PNG export to Pictures/Obfusc8.
- Reopen-and-verify export: dimensions are checked and every pixel in the selected rectangle must be opaque black before the app reports success.
- Decoding and PNG re-encoding discard source container metadata rather than copying it into the exported file.
- Rust text and bounded RGBA pixelation/opaque-fill primitives, with redaction-level presets.
- Rust unit tests and Android/Rust CI workflow.

## Important limits

- The user must manually select every sensitive area. The app does not detect faces, text, license plates, or other sensitive content automatically.
- Export verification proves only that the selected rectangle in the saved PNG is opaque black and that dimensions match. It does not prove that all sensitive information was selected or that the image is anonymous.
- The original file is left untouched. Users should handle or delete originals themselves according to their needs.
- Images are decoded and re-encoded locally. The current UI exports PNG only; it does not preserve original metadata or source format.
- Audio and video redaction are not implemented.
- The Rust RGBA primitives are library functions and are not yet called by the Android UI; Android's Bitmap pipeline provides the working image workflow.
- Pixelation remains visual obfuscation and is not appropriate for high-risk secrets. Opaque replacement is used by the Android export workflow.
- No biometric vault, encrypted storage, cloud upload, analytics, or automatic sensitive-content detection is implemented.

## Build Android

Requirements: Android Studio, JDK 17, Android SDK 35.

1. Open the repository in Android Studio.
2. Allow Gradle sync to complete.
3. Run the app on an Android 8.0+ device or emulator.

## Test Rust core

Requirements: stable Rust and Cargo.

    cd rust-core
    cargo test

## Security and privacy

- Processing is local-first. The current app does not upload images or text.
- The app uses the Android document picker rather than requesting broad storage access.
- The main workspace blocks ordinary screenshots and non-secure display capture; this does not defend against a compromised or rooted device.
- Backup/device-transfer extraction is disabled, cleartext traffic is blocked, and the app currently declares no Internet permission.
- Imported source files are capped at 50 MiB before decoding; decoded image dimensions are independently bounded.
- Image import is bounded to reduce memory-exhaustion risk. Extremely large images are rejected or sampled down before editing.
- Text matching is heuristic and can miss unusual formats or redact legitimate content. Inspect every result.
- A preview is not a secure redaction. Never share the original source when sensitive information must be removed.
- A successful image export means the saved PNG was reopened and the selected rectangle was verified. It is not a guarantee that every sensitive detail was selected.
- The project does not claim anonymity, forensic resistance, or guaranteed detection.

See SECURITY.md for vulnerability reporting guidance.

## License

GPL-3.0-only. See LICENSE.
