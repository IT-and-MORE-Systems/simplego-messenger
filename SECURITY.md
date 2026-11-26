# Security Policy

## Supported Versions

| Version | Supported          |
| ------- | ------------------ |
| latest  | :white_check_mark: |

SimpleGo Messenger is in active pre-release development (alpha). Security updates are applied
to the latest version on the main branch only.

## Reporting a Vulnerability

If you discover a security vulnerability in SimpleGo Messenger, please report it
privately using GitHub's **Private Vulnerability Reporting** feature on
this repository. Do NOT open a public issue for security vulnerabilities.

**What to expect:**
- Acknowledgment within 72 hours
- Status update within 7 days
- Coordinated disclosure after a fix is available

**What to include:**
- Description of the vulnerability
- Steps to reproduce (if applicable)
- Affected component (calculator and unlock, activation, setup assistant, notifications, network and servers, security centre, conversation, build)
- App version and build number (Settings, About), device and Android version
- Impact assessment

Vulnerabilities in the SimpleX core or protocol that are not specific to SimpleGo Messenger
should also be reported to SimpleX Chat: https://github.com/simplex-chat/simplex-chat/security

## Scope

SimpleGo Messenger is the messenger of SimpleGo for Android and desktop. Security-relevant areas include:
- The calculator disguise: the unlock code, its Argon2id record and the Keystore key, the lock on leaving the app and on screen off, recents and screen capture
- The activation content provider and the setup assistant
- Notifications, which must never show a sender, a text or a picture
- Tor-only networking: the SOCKS proxy settings, required `.onion` hosts, the locked network mode
- The built-in servers: how they are generated at build time, applied and checked on every chat start
- The device check of the security centre (key attestation, verified boot keys)
- The build: `buildSrc`, the test switches and their refusal in release builds

## Contact

For non-vulnerability security questions, open a regular GitHub issue.
