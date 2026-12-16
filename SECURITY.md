# Security Policy

## Project status

Obfusc8 is an early-development privacy tool. The current implementation provides heuristic text substitutions only. Image, audio, video, metadata sanitization, encrypted storage, and secure export are not yet implemented.

Do not use this prototype as the sole control for protecting highly sensitive information.

## Reporting a vulnerability

Please do not publish exploitable vulnerabilities, private files, personal data, or proof-of-concept payloads in public issues.

Use GitHub's private vulnerability reporting feature for this repository when available. If it is unavailable, contact the repository maintainer through a verified private contact method listed on the maintainer's GitHub profile.

Include:
- A concise impact description.
- Affected version or commit.
- Reproduction steps that do not expose real personal data.
- Any suggested mitigation.

## Security expectations

- Keep processing local unless a feature explicitly documents otherwise and obtains informed consent.
- Never log source text, media contents, credentials, or encryption keys.
- Treat all imported files as untrusted input; enforce size, format, and resource limits.
- Use authenticated encryption for vault data and never invent or hard-code keys.
- Make destructive redaction an export operation that removes underlying content, not merely a visual overlay.
- Verify exported artifacts independently and communicate uncertainty.
- Keep dependencies updated and review security-sensitive changes.

## Supported versions

Only the latest development branch is currently maintained. No stable release or security support window has been declared.
