# Obfusc8 — Full & Lite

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
- Edition-specific bounded imports: Full supports up to 50 MiB / 12 megapixels; Lite supports up to 32 MiB / 8 megapixels.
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

The Android text and opaque image-fill workflows call the Rust core through a narrow JNI boundary. Kotlin owns image selection, bitmap conversion, PNG export, and saved-file verification; Rust validates and processes the bounded RGBA8 buffer. The Full workflow caps decoded images at 12 megapixels; Lite caps them at 8 megapixels. Temporary Kotlin and Rust buffers are cleared on a best-effort basis; this is not guaranteed memory erasure.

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

The CI workflow builds two unsigned debug APKs. **Obfusc8 Full** uses `com.obfusc8.app.preview`; **Obfusc8 Lite** uses `com.obfusc8.lite.preview`. Both can be installed side by side and neither debug build replaces the corresponding production app. Release IDs are `com.obfusc8.app` (Full, retained for update compatibility) and `com.obfusc8.lite` (Lite). Release signing runs only when a `v*` tag is pushed; it builds, signs and verifies both APKs. Manual workflow dispatch builds both debug editions only.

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
3. The tag-triggered workflow builds and signs both release APKs, verifies each certificate, and attaches both to the GitHub Release.

A manual workflow run uploads both debug APKs and does not sign or publish a release. A tag push triggers signing and publishes both release APKs. The workflow fails if any signing secret is missing. The keystore is written only to the temporary GitHub runner and removed after signing.

Both editions currently share version **0.1.1** (version code 5). Full uses a 12-megapixel / 50 MiB working limit; Lite uses an 8-megapixel / 32 MiB working limit. Both are early releases; review the limitations below before relying on them for sensitive material.
## Build Android

Requirements: Android Studio, JDK 17, and Android SDK 35.

```sh
gradle --no-daemon :app:assembleFullDebug :app:assembleLiteDebug
```

The debug outputs are `app/build/outputs/apk/full/debug/app-full-debug.apk` and `app/build/outputs/apk/lite/debug/app-lite-debug.apk`. CI renames them to `Obfusc8-1-Full-debug.apk` and `Obfusc8-2-Lite-debug.apk`. Open the repository in Android Studio, allow Gradle sync to complete, and run either flavor on Android 8.0+.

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

## Edition limits

- **Full:** 50 MiB maximum source file; 12-megapixel working bitmap.
- **Lite:** 32 MiB maximum source file; 8-megapixel working bitmap for lower memory use.
- Both editions use a temporary AI-analysis copy with a maximum 1600-pixel edge; detected rectangles are mapped back to the working image.
- Temporary decode and AI-analysis bitmaps are recycled after use.
- AI detections remain suggestions. Review every suggested region and manually check the full image before exporting.

Both limits are intentional memory/performance trade-offs. Very high-resolution originals are downsampled during import; keep an untouched original separately if full-resolution archival quality is required.
