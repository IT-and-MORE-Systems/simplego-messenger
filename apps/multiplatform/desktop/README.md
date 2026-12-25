<p align="center"><img src="../../../.github/assets/simplego_messenger_banner.png" alt="SimpleGo Messenger" width="100%"></p>

<h1 align="center">SimpleGo Desktop</h1>

<p align="center">
  <strong>SimpleGo Messenger on the laptop: the same messenger, for Linux x86_64, running inside SimpleGo OS.</strong>
</p>

<p align="center">
  <a href="../../../LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg" alt="License"></a>
  <a href="../../../docs/desktop/release-info/v0.1.0-alpha.md"><img src="https://img.shields.io/badge/version-0.1.0--alpha-orange.svg" alt="Version"></a>
  <a href="../../../docs/desktop/BUILD_SYSTEM.md"><img src="https://img.shields.io/badge/platform-Linux%20x86__64-lightgrey.svg" alt="Platform"></a>
</p>

---

## What it is

SimpleGo Desktop is not a product of its own: it is [SimpleGo Messenger](../../../README.md) on the laptop, part of
the [SimpleGo security suite](#the-simplego-security-suite). It runs on Linux x86_64 and is made to run inside
[SimpleGo OS](https://github.com/IT-and-MORE-Systems/simplego-os). Like the phone app it is a fork of
[SimpleX Chat](https://github.com/simplex-chat/simplex-chat) and keeps its core: no phone number, no account, no user
identifier, every chat end-to-end encrypted. This version is based on SimpleX Chat 7.1.10.

A laptop protects less than a Pixel with GrapheneOS: the desktop app has no Android Keystore and no device check, so
it relies on the laptop's system and on the protection mode described below.

The app's code is in this folder (`desktop`) and in `../common/src/desktopMain`, next to the code it shares with the
phone app.

## What it does today

- **Activation.** At the first start the app is activated with a signed activation file and its code. Until then it
  makes no network connection. A release build does not yet contain a release key, so it activates no file; a test
  build also trusts the TEST ONLY key of the test files.
- **Own servers only.** SimpleX Chat's preset operators are off; the app uses exactly the SMP and XFTP servers and the
  network mode of the activation file, applies them at every start of the chat and reads them back.
- **Tor through the system's Tor.** The connections go through the SOCKS proxy of the Tor service of the system
  (`127.0.0.1:9050`) with onion hosts, or directly where the activation file allows it.
- **Protection mode.** Optional and off by default. With it on, the app starts as a working calculator, and only the
  calculator code, typed as a calculation, opens the messenger; before that nothing of the messenger runs. The code
  wraps the data key that seals the database key and the activation record.
- **Vault.** Notes, photos and files on the laptop, in folders, kept in the encrypted database and the app's
  encrypted files.
- **GO.** The GO button in the dock opens the menu in the sidebar, its gestures open the boards, and with protection
  mode on a double click shows the calculator again.

The known limits of this version are in the [release notes](../../../docs/desktop/release-info/v0.1.0-alpha.md#known-limits).

## Build

The Linux app is built from a fresh clone in SimpleX Chat's pinned build image, with every native library built from
source: [docs/desktop/BUILD_SYSTEM.md](../../../docs/desktop/BUILD_SYSTEM.md). Compiling and testing without the
native libraries: [docs/desktop/DEVELOPMENT.md](../../../docs/desktop/DEVELOPMENT.md).

## Documentation

| Resource | Link |
|:---------|:-----|
| Architecture | [docs/desktop/ARCHITECTURE.md](../../../docs/desktop/ARCHITECTURE.md) |
| Security model | [docs/desktop/SECURITY_MODEL.md](../../../docs/desktop/SECURITY_MODEL.md) |
| Development | [docs/desktop/DEVELOPMENT.md](../../../docs/desktop/DEVELOPMENT.md) |
| Build system | [docs/desktop/BUILD_SYSTEM.md](../../../docs/desktop/BUILD_SYSTEM.md) |
| Release notes | [docs/desktop/release-info/v0.1.0-alpha.md](../../../docs/desktop/release-info/v0.1.0-alpha.md) |
| Third-party notices | [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), [docs/desktop/LEGAL.md](../../../docs/desktop/LEGAL.md) |
| Legal notices | [docs/desktop/TRADEMARK.md](../../../docs/desktop/TRADEMARK.md), [docs/desktop/DISCLAIMER.md](../../../docs/desktop/DISCLAIMER.md) |

## Version and licence

Version `0.1.0-alpha`. SimpleGo Desktop and the SimpleX Chat code it is based on are licensed under the
[AGPL-3.0](../../../LICENSE). "SimpleGo", the SimpleGo mark and wordmark are trademarks of IT & MORE Systems and are not
licensed under the AGPL-3.0 (see [docs/desktop/TRADEMARK.md](../../../docs/desktop/TRADEMARK.md)).

## The SimpleGo security suite

| Part | Link | What it does |
|:-----|:-----|:-------------|
| SimpleGo Messenger | [simplego-messenger](https://github.com/IT-and-MORE-Systems/simplego-messenger) (this repository) | The messenger on the phone, today on a Pixel with GrapheneOS; the iPhone app is in preparation |
| SimpleGo Desktop | [simplego-messenger/apps/multiplatform/desktop](https://github.com/IT-and-MORE-Systems/simplego-messenger/tree/main/apps/multiplatform/desktop) | The same messenger on the laptop; runs inside SimpleGo OS |
| SimpleGo OS | [simplego-os](https://github.com/IT-and-MORE-Systems/simplego-os) | The hardened laptop system; off means encrypted |
| SimpleGo Server | [simplego-server](https://github.com/IT-and-MORE-Systems/simplego-server) | Our own relay servers for messages and files, onion only |
| SimpleGo Phone | [simplego-phone](https://github.com/IT-and-MORE-Systems/simplego-phone) | Our own phone with an ESP32-P4 and a touchscreen |
| SimpleGo Hardware | [SimpleGo](https://github.com/IT-and-MORE-Systems/SimpleGo) | The ESP32 messenger: dedicated secure communication devices |
| SimpleGo MCU | [simplego-mcu](https://github.com/IT-and-MORE-Systems/simplego-mcu) | Control and automation on ESP32 microcontrollers |
| SimpleGo Provisioning | [simplego-provisioning](https://github.com/IT-and-MORE-Systems/simplego-provisioning) | The admin tool: checks, prepares, activates and delivers every device of a customer, sets its options, prepares its groups and directory |
| SimpleGo Distribution | [simplego-distribution](https://github.com/IT-and-MORE-Systems/simplego-distribution) | Install images and packages, built from source |
