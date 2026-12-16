# Security Policy

## Project status

Obfusc8 is an early-development, local-first Android privacy tool with a Rust processing core. Current functionality includes heuristic text preview and manually selected image-region replacement with a new PNG export and a limited saved-output check. Audio/video processing, biometric authentication, encrypted vault storage, automated sensitive-content detection, and forensic-grade secure deletion are not implemented.

Do not rely on this prototype as the sole protection for highly sensitive or safety-critical information.

## Reporting a vulnerability

Please do not publish exploitable vulnerabilities, private files, personal data, or proof-of-concept payloads in public issues.

Use GitHub's private vulnerability reporting feature for this repository when available. If it is unavailable, contact the repository maintainer through a verified private contact method listed on the maintainer's GitHub profile.

Include:
- A concise impact description.
- Affected version or commit.
- Reproduction steps that use synthetic data.
- Any suggested mitigation.

## Current security controls

- Android manifest requests no Internet, broad storage, contacts, microphone, camera, or location permission.
- Android backup and device-transfer extraction are disabled by policy.
- Cleartext network traffic is disabled; no app network client is configured.
- FLAG_SECURE is enabled on the main workspace to block ordinary screenshots and non-secure display capture.
- Images are imported through Android's system document picker and read with a 50 MiB input cap.
- Decoded images have a hard source-pixel ceiling and a 25-megapixel processing ceiling.
- Export is a new flattened PNG; on Android 10+, it remains pending until the saved output has been reopened and checked.
- Failed exports are deleted where possible. The original source is not modified.
- CI uses read-only repository permissions.

## Security boundaries and limitations

- Screenshot blocking is a platform control, not protection against a compromised OS, rooted device, external camera, or privileged capture.
- Android backup flags do not prevent extraction by malware with sufficient device privileges.
- A successful export check verifies only the selected rectangle and output dimensions. It cannot prove the user selected every sensitive detail.
- The source file is intentionally retained. Users must manage originals separately.
- Clearing a byte array is best-effort and does not guarantee removal of copies held by the runtime, decoder, operating system, or storage.
- No claim of anonymity, forensic resistance, or guaranteed secure deletion is made.
- The current Android app does not upload content. Reassess this policy before adding any network feature.

## Secure development expectations

- Keep processing on-device unless a future feature clearly documents remote processing and obtains informed consent.
- Never log source text, media contents, credentials, tokens, or encryption keys.
- Treat imported files as hostile input; enforce byte, dimension, format, and resource limits before decoding.
- Do not use pixelation or blur for high-risk secrets; use opaque replacement and flattening.
- Do not store cryptographic keys in source code, preferences, logs, or build artifacts.
- Use authenticated encryption for any future vault, with vetted platform-backed key management.
- Keep dependencies current, review dependency changes, and run tests before merging.
- Do not describe a feature as secure until its end-to-end behavior has been tested.

## Supported versions

Only the latest development branches are currently maintained. No stable release or security support window has been declared.
