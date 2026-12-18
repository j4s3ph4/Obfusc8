# Obfusc8 Lite

**Obfusc8** is a local-first privacy and media-redaction toolkit by **f4lkN Studios**. It combines an Android application built with Kotlin and Jetpack Compose with a Rust processing core, with the goal of helping people remove sensitive information from content before sharing it.

> **Development status: early-stage.** The current Android workflow supports manual image-region redaction, flattened PNG export, and a limited check of the saved output. Obfusc8 is not yet a complete media-sanitization, anonymity, or forensic-security product.

## What Obfusc8 aims to provide

- A clean, privacy-focused workspace for preparing content before sharing.
- Manual redaction of sensitive image regions using opaque replacement.
- Pattern-based text redaction for common identifiers such as email addresses and phone numbers.
- A Rust core for bounded, reusable text and image-processing primitives.
- Local-first processing, clear privacy boundaries, and safer export handling.
- A cross-platform architecture, with Android first and desktop support planned.

## Current implementation

### Android application

- Kotlin + Jetpack Compose interface.
- Kotlin + Jetpack Compose interface with text redaction delegated through JNI to the Rust core (no silent Kotlin fallback).
- Local text preview for email addresses and phone-like sequences, with a 1 MiB input limit.
- Image import through Android's system document picker.
- Bounded source-file reads (32 MiB maximum) and bounded image decoding (maximum 8 megapixels after sampling).
- Manual drag-to-select rectangular redaction.
- Bundled, offline ML Kit OCR and face detection to suggest candidate redaction regions on-device; recognized text is not retained by the scanner.
- Candidate review overlays, next-suggestion navigation, and one-pass export of up to 100 reviewed AI regions.
- Opaque black replacement on a newly flattened bitmap; the source bitmap is not modified.
- New PNG export to Pictures/Obfusc8.
- Reopen-and-check of the saved PNG: dimensions are checked and every pixel in the selected region must be opaque black before success is reported.
- Screenshot and non-secure display-capture blocking on the main workspace.
- Local encrypted recovery vault for one untouched image original, supporting a 6–12 digit PIN or a 16–128 character passphrase. New vault items use versioned AES-256-GCM encryption with a non-exportable Android Keystore HMAC key; legacy PIN vault items remain readable. Recovery restores the original into the workspace and does not undo a redacted export.
- Android backup/device-transfer exclusion and cleartext network traffic disabled. The app currently declares no Internet permission.

### Rust processing core

- Heuristic email and phone text substitutions.
- Bounded RGBA8 pixelation and opaque-fill primitives.
- Basic, Enhanced, Strong, and Maximum image treatment presets.
- Unit tests for redaction behavior, buffer validation, and invalid regions.

The Android text and opaque image-fill workflows call the Rust core through a narrow JNI boundary. Kotlin owns image selection, bitmap conversion, PNG export, and saved-file verification; Rust validates and processes the bounded RGBA8 buffer. The Android workflow caps decoded images at 8 megapixels. Temporary Kotlin and Rust buffers are cleared on a best-effort basis; this is not guaranteed memory erasure.

## Security and privacy model

Obfusc8 is designed around local processing and data minimization:

- No image or text upload, cloud processing, analytics, or advertising integration is implemented.
- No broad storage, contacts, microphone, camera, location, or Internet permission is currently declared.
- Imported files are size-limited before decoding, and image dimensions are independently bounded.
- The Android workspace blocks ordinary screenshots and non-secure display capture.
- Backup/device-transfer extraction is disabled for app data.
- Cleartext network traffic is disabled.
- Export creates a new flattened PNG rather than modifying the original file.
- Temporary import/export byte arrays are cleared on a best-effort basis.

These controls reduce common exposure paths; they do not protect against a rooted or compromised device, privileged malware, external cameras, or operating-system vulnerabilities.

## Important limitations

- AI-assisted face and OCR candidate suggestions are available for imported images, but they are not exhaustive or guaranteed. Users must inspect the entire image and may add manual selections. License plates, arbitrary objects, and every document/ID format are not reliably detected.
- Export verification checks every rectangle supplied to the exporter and the output dimensions. It cannot prove that every sensitive detail was detected or selected.
- The original source file is intentionally left untouched. Users must manage originals separately.
- Byte-array clearing is best effort and does not guarantee memory erasure.
- Pixelation is visual obfuscation and may reveal information; opaque replacement is preferred for sensitive image regions.
- Audio redaction, video redaction, EXIF/container metadata tools, biometric authentication, multi-item vault management, and secure deletion are not implemented. The recovery vault stores one latest image item in app-private no-backup storage; it is an early implementation, not an audited password-vault product. Passphrase entry is held in Compose UI state as a String while the dialog is open, so the app cannot guarantee its erasure from memory.
- OCR and face inference use bundled ML Kit models locally; the app does not upload images or recognized text. Model accuracy varies by image quality, language, orientation, and device.
- No anonymity, forensic resistance, or guaranteed secure erasure is claimed.

## Roadmap

1. Complete and review the current Android security and export workflow.
2. Add robust image format handling, metadata inspection/removal, and stronger saved-artifact verification.
3. Expand the recovery vault with item management, recovery-file validation, and dedicated security tests.
4. Explore audio and video redaction with clear preview, export, and verification boundaries.
5. Expand to desktop platforms after the security model and shared core stabilize.

## Android APK builds and signed releases

The CI workflow builds an unsigned debug APK for testing with the separate package ID `com.obfusc8.app.preview`, so it can be installed alongside an existing Obfusc8 app without overwriting its local vault. Release signing runs only when a `v*` tag is pushed; it builds the release variant, signs it, verifies the APK certificate, and uploads the signed APK artifact. A pushed `v*` tag also publishes a GitHub Release with the signed APK attached. Manual workflow dispatch currently runs the debug build only.

### One-time release-key setup

Create and retain the release keystore on a trusted machine. Do not commit it, upload it to an issue, or send its passwords in chat. Keep an offline backup: losing the signing key can prevent users from installing updates over an existing release.

```sh
keytool -genkeypair -v -keystore obfusc8-release.jks -alias obfusc8-release -keyalg RSA -keysize 4096 -validity 10000
```

In the repository, open **Settings → Secrets and variables → Actions** and add these repository secrets:

- `ANDROID_KEYSTORE_BASE64`: base64 encoding of the JKS file (Linux: `base64 -w 0 obfusc8-release.jks`; macOS: `base64 obfusc8-release.jks | tr -d '\\n'`).
- `ANDROID_KEYSTORE_PASSWORD`: keystore password.
- `ANDROID_KEY_ALIAS`: `obfusc8-release` (or the alias you chose).
- `ANDROID_KEY_PASSWORD`: private-key password.

Never paste secret values into source files, workflow logs, issues, or pull requests. Restrict who can change release workflows and trigger releases.

### Build and publish

1. Add the four Actions secrets above.
2. After the debug APK passes device testing and the release code is approved and merged, create and push a version tag such as `v0.1.1` on the intended release commit.
3. The tag-triggered workflow builds and signs the release APK, verifies its certificate, and attaches it to the GitHub Release.

A manual workflow run uploads only the debug APK and does not sign or publish a release. A tag push triggers signing and publishes the release. The workflow fails if any signing secret is missing. The keystore is written only to the temporary GitHub runner and removed after signing.

Lite release: **0.1.1** (version code 5). This is an early release; review the limitations below before relying on it for sensitive material.
## Build Android

Requirements: Android Studio, JDK 17, and Android SDK 35.

1. Open the repository in Android Studio.
2. Allow Gradle sync to complete.
3. Run the app on an Android 8.0+ device or emulator.

## Test Rust core

Requirements: stable Rust and Cargo.

```sh
cd rust-core
cargo test
```

## Security reporting

Please do not publish exploitable vulnerabilities, personal data, or sensitive proof-of-concept files in public issues. See [SECURITY.md](SECURITY.md) for reporting guidance and the current security boundaries.

## License

GPL-3.0-only. See [LICENSE](LICENSE).

---

**Created by f4lkN Studios**

## Lite performance

The Android image pipeline is designed to keep memory use bounded across a broad range of Android devices:

- Imported image files are limited to 32 MiB and decoded to a maximum working size of 8 megapixels.
- Images with unusually large encoded dimensions are rejected before full decoding.
- OCR and face detection run on a temporary analysis copy with a maximum 1600-pixel edge; detected rectangles are mapped back to the working image.
- Temporary decode and AI-analysis bitmaps are recycled after use.
- AI detections remain suggestions. Review every suggested region and manually check the full image before exporting.

The 8-megapixel working limit is an intentional memory/performance trade-off. Very high-resolution originals are downsampled during import; keep an untouched original separately if full-resolution archival quality is required.
