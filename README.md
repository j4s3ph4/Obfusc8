# Obfusc8

Obfusc8 is a privacy-first, local-first Android multimedia redaction project with a Rust processing core.

## Current starter scope
- Android app shell built with Kotlin and Jetpack Compose.
- Local text redaction preview for email addresses and phone-like number sequences.
- Separate Rust library containing a matching text-redaction core and a unit test.
- Original input is not modified by the preview flow.

## Planned modules (not yet implemented)
- Image blur/pixelation and EXIF/metadata removal.
- Audio section muting/obscuring and metadata removal.
- Video region blur/pixelation, audio muting, and metadata removal.
- PIN plus biometric app lock, encrypted private vault, export flows, batch processing, and theme preference.

## Build the Android starter
Requires Android Studio, JDK 17, and Android SDK 35.

1. Open this folder in Android Studio.
2. Allow Gradle sync to finish.
3. Run the `app` configuration on an Android device or emulator.

## Test the Rust core
Requires Rust and Cargo:

```sh
cd rust-core
cargo test
```

## Privacy and safety notes
- This starter performs text substitutions only; it is not a complete secure-redaction system.
- Regex matching can miss unusual formats or redact innocent number sequences. Review every preview.
- A redaction is only safe to share after the redacted output is exported as a new file and verified. Do not assume covering text visually is irreversible.
- No network upload or analytics code is included in this starter.

## License
GPL3 (see LICENSE).
