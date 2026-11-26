<h1 align="center">SimpleGo Messenger</h1>

<p align="center">
  <strong>A private messenger for Android and desktop, a fork of SimpleX Chat: Tor only, no phone number, no account.</strong><br>
  Messages and files go end-to-end encrypted through the SimpleX relays of your own group, reached only over Tor. On the phone the app looks and works like a calculator.
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg" alt="License"></a>
  <a href="docs/release-info/v0.1.0-alpha.md"><img src="https://img.shields.io/badge/version-0.1.0--alpha-orange.svg" alt="Version"></a>
  <a href="#getting-started"><img src="https://img.shields.io/badge/platform-Android%20%7C%20desktop-lightgrey.svg" alt="Platform"></a>
</p>

---

## What it is

SimpleGo Messenger is the messenger of the SimpleGo system. It is built on SimpleX Chat 7.1.4 and keeps its core: the SimpleX Messaging Protocol, which has no user identifiers at all, and its end-to-end encryption. On top of that it changes what the app connects to and how it looks on the phone:

- It talks only to the relays built into the app for your group, and only over Tor. The preset SimpleX and Flux servers are off.
- Calls are removed, because WebRTC does not go through Tor.
- On Android the launcher shows a working calculator. The messenger opens only after the personal code is typed into it, and locks again when it leaves the screen.
- Notifications show only the calculator's name.

It is delivered on prepared phones: activated at delivery, then set up by its owner with the setup assistant.

---

## Security stack

| Layer | What SimpleGo Messenger uses | What it is for |
|:------|:-----------------------------|:---------------|
| **End-to-end encryption** | The SimpleX double ratchet; direct chats add a post-quantum key exchange | Only the people in a chat can read its messages and files. |
| **Relays** | SMP relays for messages, XFTP relays for files, with one-way message queues and no user identifiers | The relays pass on encrypted data; there is no user identifier for them to link conversations by. |
| **Servers** | Only the relays built into the app at build time; every preset operator is off; the list is applied and checked on every start of the chat | The app's own message queues and files are only on the group's relays. |
| **Network** | Tor through a SOCKS proxy on the phone (`localhost:9050`), `.onion` hosts required, network mode "Tor only" stored and locked | Relays and the network do not see the IP address of the phone. |
| **On the phone** | Calculator disguise; unlock code stored as an Argon2id hash in a record encrypted with a key of the Android Keystore; lock on leaving the app and on screen off; notifications without content | Someone holding the phone sees a calculator, not a messenger. |
| **Device check** | Android key attestation against Google's attestation roots and the published GrapheneOS verified boot keys | The security centre shows whether the phone runs a verified GrapheneOS with a locked bootloader. |

What each layer does and does not protect against is described in [docs/SECURITY_MODEL.md](docs/SECURITY_MODEL.md).

---

## Use cases

- A closed group, such as a team, an office or a family, that runs its own onion-only relays and wants none of its messages on other servers.
- People who carry a phone that others may pick up or look at, and who do not want a messenger to be visible on it.
- Phones with GrapheneOS on Google Pixel hardware, where the security centre can check the device.

---

## Getting started

SimpleGo Messenger is in alpha. Phones are prepared and delivered by IT & MORE Systems; there is no public download yet.

### Build from source

Requirements: JDK 17, the Android SDK, and the submodules of this repository (`git submodule update --init`).

1. **Native libraries.** The core is a native library that is not in the repository. Put `libsimplex.so` and `libsupport.so` for arm64-v8a into `apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a/`. They are built from the core of this repository with nix, as `scripts/android/build-android.sh` does (the flake outputs `aarch64-android:lib:simplex-chat` and `aarch64-android:lib:support`).
2. **Servers.** The relays of the app are built in from two files in a folder outside the repository; without them the build stops. Use your own SMP and XFTP servers, reachable as v3 `.onion` addresses. The values below are fake and only show the format:

   `servers.txt`, at least one `smp://` and one `xftp://` line:

   ```text
   # scheme://<server fingerprint, 43 characters>:<password>@<v3 onion host>[,<second onion host>][:<port>]
   smp://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:example-password@exampleexampleexampleexampleexampleexampleexampleexample.onion
   xftp://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:example-password@exampleexampleexampleexampleexampleexampleexampleexample.onion:443
   ```

   `support-address.txt`, exactly one SimpleX contact address (`simplex:/` or `https://`, with the part after `#`), for example the address of your support profile:

   ```text
   simplex:/contact#/?v=2-7&smp=EXAMPLE-ONLY
   ```

   Empty lines and lines starting with `#` are ignored. Details are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md#the-servers-folder).
3. **`apps/multiplatform/local.properties`** (git-ignored, never committed):

   | Key | Value |
   |:----|:------|
   | `sdk.dir` | path of the Android SDK |
   | `simplego.secretsDir` | path of the folder with `servers.txt` and `support-address.txt` |
   | `simplego.applicationId` | optional; the application id of the app, default `dev.simplego.messenger` |

4. **Build** a test APK (`staging`: not debuggable, signed with the local debug key):

   ```bash
   cd apps/multiplatform
   ./gradlew --max-workers=1 :android:assembleFossStaging
   ```

   On Windows use `gradlew.bat`. Gradle needs JDK 17 (`JAVA_HOME`).

Further commands, the tests and the desktop build are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

---

## Documentation

| Resource | Link |
|:---------|:-----|
| Architecture | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) |
| Security model | [docs/SECURITY_MODEL.md](docs/SECURITY_MODEL.md) |
| Development and build | [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md) |
| Release notes | [docs/release-info/](docs/release-info/) |
| Third-party notices of the Android app | [apps/multiplatform/android/THIRD_PARTY_NOTICES.md](apps/multiplatform/android/THIRD_PARTY_NOTICES.md) |
| Contributing guidelines | [CONTRIBUTING.md](CONTRIBUTING.md) |
| Security policy | [SECURITY.md](SECURITY.md) |
| Legal notices | [docs/LEGAL.md](docs/LEGAL.md), [docs/TRADEMARK.md](docs/TRADEMARK.md), [docs/DISCLAIMER.md](docs/DISCLAIMER.md) |

Security vulnerabilities should be reported privately via GitHub's [vulnerability reporting](https://github.com/IT-and-MORE-Systems/simplego-messenger/security) feature.

---

## License

| Component | License |
|:----------|:--------|
| SimpleGo Messenger and the SimpleX Chat code it is based on | [AGPL-3.0](LICENSE) |
| Calculator module (`apps/multiplatform/calculator`, from the GrapheneOS calculator) | Apache License 2.0, see [THIRD_PARTY_NOTICES.md](apps/multiplatform/android/THIRD_PARTY_NOTICES.md) |
| Fonts Space Grotesk and Inter | SIL Open Font License 1.1 |
| Graphic assets of SimpleX Chat Ltd in this repository | see [assets/ASSETS_LICENSE.md](assets/ASSETS_LICENSE.md) |
| "SimpleGo", the SimpleGo mark and wordmark | Trademarks of IT & MORE Systems, not licensed under the AGPL-3.0; a modified version must use its own name and logo (see [docs/TRADEMARK.md](docs/TRADEMARK.md)) |

Every third-party component is listed in [docs/LEGAL.md](docs/LEGAL.md).

## Acknowledgments

[SimpleX Chat](https://github.com/simplex-chat/simplex-chat) (the app and core this messenger is built on) - [The Tor Project](https://www.torproject.org/) (anonymous networking) - [GrapheneOS](https://grapheneos.org/) (the calculator app and the verified boot keys of the device check) - [argon2kt](https://github.com/lambdapioneer/argon2kt) (Argon2id on Android) - [Space Grotesk](https://github.com/floriankarsten/space-grotesk) and [Inter](https://github.com/rsms/inter) (fonts)

---

<p align="center">
  <i>SimpleGo is an independent open-source project by IT and More Systems, Recklinghausen, Germany.</i><br>
  <i>SimpleGo uses the open-source SimpleX Messaging Protocol (AGPL-3.0) for interoperable message delivery and Tor for anonymous networking.</i><br>
  <i>It is not affiliated with or endorsed by any third party. See <a href="docs/DISCLAIMER.md">docs/DISCLAIMER.md</a> for full legal notices.</i>
</p>
