# Contributing to SimpleGo Messenger

Thank you for considering contributing to SimpleGo Messenger!

---

## Code of Conduct

This project is governed by our Code of Conduct (CODE_OF_CONDUCT.md). By participating, you are expected to uphold this code.

---

## Getting Started

### Before You Start

1. Check existing issues - Your idea might already be discussed
2. Read the documentation - Familiarize yourself with the README, docs/ARCHITECTURE.md and docs/SECURITY_MODEL.md
3. Discuss first - For significant changes, open an issue before coding

### Types of Contributions

| Contribution | Description |
|--------------|-------------|
| Bug Reports | Found a bug? Let us know! |
| Feature Requests | Have an idea? We would love to hear it! |
| Documentation | Typos, clarifications, examples |
| Code | Bug fixes, features |
| Translations | Texts of the app in more languages |
| Device Testing | Test on other phones (GrapheneOS and stock Android) |

Changes to the SimpleX core (the Haskell code in `src/`) or to the protocol belong upstream, to [SimpleX Chat](https://github.com/simplex-chat/simplex-chat). This repository keeps the core of the SimpleX Chat release it is based on.

---

## Development Setup

### Prerequisites

| Component | Version |
|-----------|---------|
| JDK | 17 |
| Gradle | 8.12 (wrapper in `apps/multiplatform`) |
| Android SDK | compileSdk and targetSdk 36, minSdk 26 |
| Kotlin | 2.1.20 |
| Compose Multiplatform | 1.8.2 |
| GHC and cabal (core only) | GHC 9.6.3, cabal 3.10.2.0 |

Build steps are in docs/DEVELOPMENT.md.

---

## Rules for Changes

1. **Tor only.** No change may open a connection outside Tor or to a server that is not one of the built-in relays.
2. **No control without a backend.** Every switch or choice in the app must change the behaviour for real.
3. **Nothing on the lock screen.** Notifications show only the calculator's name; no sender, text or picture.
4. **No secrets.** Never commit server or onion addresses of real servers, keys, passwords, keystores, `local.properties` or personal data. Servers are supplied at build time through `simplego.secretsDir`.
5. **Stay close to upstream.** Keep the Android namespace `chat.simplex.app` and the Kotlin package names, and change upstream files only as far as needed, so that SimpleX Chat releases can be merged.
6. **English by default.** Every text of the app is English first; German is the second language.
7. **Licences.** Code taken from other projects keeps its licence header and is listed in docs/LEGAL.md; changed files of the calculator say so under their licence header.

### Commit Messages

Conventional Commits, one module per commit:

```
feat(unlock): lock on screen off
fix(notifications): calculator name in the phone's language
docs(readme): describe the security stack
```

### Pull Requests

- One topic per pull request
- Describe what you tested and on which phone or desktop
- Screenshots for user interface changes, without real contacts or server addresses
