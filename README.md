<p align="center">
  <img src=".github/assets/simplego_messenger_banner.png" alt="SimpleGo Messenger" width="1200" height="300">
</p>

<h1 align="center">SimpleGo Messenger</h1>

<p align="center">
  <strong>The messenger of the SimpleGo security suite: private chats for Android and desktop, a fork of SimpleX Chat, with no phone number and no account.</strong><br>
  End-to-end encrypted with the SimpleX double ratchet and a post-quantum key exchange, carried only over Tor by the relays of its own customer, and on the phone it opens through a working calculator, the Incognito App.
</p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/License-AGPL--3.0-blue.svg" alt="License"></a>
  <a href="docs/release-info/v0.1.0-alpha.md"><img src="https://img.shields.io/badge/version-0.1.0--alpha-orange.svg" alt="Version"></a>
  <a href="#getting-started"><img src="https://img.shields.io/badge/platform-Android%20%7C%20desktop-lightgrey.svg" alt="Platform"></a>
  <a href="https://simplego.dev"><img src="https://img.shields.io/badge/web-simplego.dev-blue.svg" alt="Website"></a>
</p>

---

## What it is

SimpleGo Messenger is the messenger of the [SimpleGo security suite](#the-simplego-security-suite). It runs on Android and on the desktop; the iPhone app is in preparation. It is a fork of [SimpleX Chat](https://github.com/simplex-chat/simplex-chat) and keeps its core: there is no phone number, no account and no user identifier, and every chat is end-to-end encrypted with the SimpleX double ratchet; direct chats add a post-quantum key exchange. In this version every connection goes through Tor and only to the relays built in for the customer.

---

## Why SimpleGo Messenger

SimpleGo is built on SimpleX and made simpler, more structured, more configurable, better guided and more secure. This is what the code does:

- **The GO button.** One central round GO button runs the app. Tap it for the menu boards (one-time link, scan, address, archive, lists, settings); slide it to the right for the QR scanner and to the left for a new one-time link, it opens sideways and says what it will do; pull it down to search; hold it for the security centre. A double tap runs the function assigned to it, at first Standby, which locks to the calculator. The two sides of the bar around GO hold up to four quick functions each: Standby, Deactivate, Mute and the calculator's hints. Which function sits where is an assignment kept per profile, not part of the design; the double tap is chosen in Settings, GO. The automatic lock has its own choice in Settings, Lock. In the conversation a multifunction GO sends the text, opens the attachments and the one-time link with a tap, and records a voice message while held (slide left to cancel, slide up to lock).
- **One way through the app.** The messenger starts with the private conversations. A touch of the bar at the top brings out one row with the other sections: Groups, Vault and Apps. Groups takes the place of the list; the Vault and the Apps open as a page from under the row. GO leads home from every page; over the Groups it opens the menu, which starts with "New group" there. At the left of the list stands the favourites bar: the views, Apps, chats, groups and areas of the Vault that are used most, one tap away, in an order of one's own. A chat or a group is added and removed with the arrow of its row, an App or an area of the Vault with a long press on it, a settings page with the star in its header; an entry is only a link and is kept sealed per profile; the bar can be switched off in the settings. Every row of the list has an arrow at its right, which folds the conversation open: it moves to the top, the other rows fade out, and quiet lines come out below it with what can be done with it, from the favourite and the mark as read to its info page, the security code, clearing the history, leaving and deleting. What takes something away asks first, in the same line. GO is then the X that closes it. Text comes in four sizes: until one is chosen, the messenger follows the font size of Android.
- **Settings.** One menu, the same as on the SimpleGo Phone: your profile, the Apps, and the groups Connection, Privacy and Device. Every row says in its second line what is set. Lock chooses what the automatic lock does, Standby or Deactivated, and has "Lock now". Relays shows every relay of the profile with its state, of an onion host only the first and the last four characters of the name. Text size is chosen with a sample message that follows at once. A setting that cannot be stored goes back to what it was, and the bar over the Dock says so.
- **Apps.** Groups, Vault, Incognito and Tor are Apps of the messenger with a name, a version, a state and settings of their own. Groups and the Vault can be switched off, removed and brought back, per profile. An App that is off leaves no tile, no function and no notification behind. Removing the Vault deletes everything in it, after a warning over the whole screen; removing Groups leaves every group, tells its members, and deletes the groups with all their messages from the phone. Without a network that waits until the phone is connected again.
- **Groups on Android.** Groups are the Groups App and are on. An invitation is never accepted by itself. While the App is off, no group can be joined, invitations are not offered, a group link is an invalid link and nothing of a group is announced. Channels and business chats are not part of this version, and on the desktop groups stay off.
- **Setup assistant.** A delivered phone is activated at handover. Typing the activation code into the calculator starts a guided first start, in English with German one tap away: language, theme, notifications, profile name and the personal calculator code. There is nothing to configure by hand.
- **Protection.**
  - The launcher shows a working calculator, based on the GrapheneOS calculator. Only the personal code, typed as a calculation, opens the messenger, and it locks again when it leaves the screen or the screen turns off, as Standby or Deactivated, chosen in Settings, Lock.
  - The code is never stored: only an Argon2id hash of it, in a record encrypted with a key of the Android Keystore.
  - Notifications show only the calculator's name and icon.
  - The calculator, the setup assistant and the messenger cannot be captured in screenshots or screen recordings (the messenger's screen protection is on by default), and the messenger leaves no preview in the recent apps screen.
  - The security centre checks Tor, the servers, the network mode, the lock, the notifications and the device itself, with Android key attestation against the published GrapheneOS keys.
  - Every connection goes through Tor, only to the customer's own relays.
- **Configurable.** One package with options, set in the setup assistant or in [SimpleGo Provisioning](https://github.com/IT-and-MORE-Systems/simplego-provisioning), and every function switchable off in the settings. Version 0.1.0-alpha ships with secure defaults and the switches of the Apps; the others arrive in the next alpha versions ([one package with options](#one-package-with-options)).
- **Structured for organisations.** Groups and the directory are prepared by the admin tool before handover (in preparation, see [prepared for organisations](#prepared-for-organisations)).
- **Stable base.** SimpleGo follows SimpleX Chat releases only, never its development branch, and every release is verified before it goes in. This version is based on SimpleX Chat 7.1.10, the newest stable release in December 2026.

---

## The SimpleGo security suite

SimpleGo is one security suite. Messenger, desktop, operating system, phone, hardware and admin tool belong together:

| Part | Link | What it does |
|:-----|:-----|:-------------|
| SimpleGo Messenger | [simplego-messenger](https://github.com/IT-and-MORE-Systems/simplego-messenger) (this repository) | The messenger on the phone, today on a Pixel with GrapheneOS; the iPhone app is in preparation |
| SimpleGo Desktop | [simplego-messenger/apps/multiplatform/desktop](https://github.com/IT-and-MORE-Systems/simplego-messenger/tree/main/apps/multiplatform/desktop) | The same messenger on the laptop; runs inside SimpleGo OS |
| SimpleGo OS | [simplego-os](https://github.com/IT-and-MORE-Systems/simplego-os) | The hardened laptop system; off means encrypted |
| SimpleGo Server | [simplego-server](https://github.com/IT-and-MORE-Systems/simplego-server) | Our own relay servers for messages and files, onion only |
| SimpleGo Phone | [simplego-phone](https://github.com/IT-and-MORE-Systems/simplego-phone) | Our own phone with an ESP32-P4 and a touchscreen |
| SimpleGo MCU | [simplego-mcu](https://github.com/IT-and-MORE-Systems/simplego-mcu) | Control and automation on ESP32 microcontrollers |
| SimpleGo Provisioning | [simplego-provisioning](https://github.com/IT-and-MORE-Systems/simplego-provisioning) | The admin tool: checks, prepares, activates and delivers every device of a customer, sets its options, prepares its groups and directory |
| SimpleGo Distribution | [simplego-distribution](https://github.com/IT-and-MORE-Systems/simplego-distribution) | Install images and packages, built from source |

### How the parts work together

[SimpleGo Provisioning](https://github.com/IT-and-MORE-Systems/simplego-provisioning) prepares and delivers the phones and laptops of a customer. The customer's own relays carry the messages, reached only over Tor. [SimpleGo Messenger](https://github.com/IT-and-MORE-Systems/simplego-messenger) runs on the phone; [SimpleGo Desktop](https://github.com/IT-and-MORE-Systems/simplego-messenger/tree/main/apps/multiplatform/desktop) runs inside [SimpleGo OS](https://github.com/IT-and-MORE-Systems/simplego-os) on the laptop. [SimpleGo Phone](https://github.com/IT-and-MORE-Systems/simplego-phone) (in development) speaks the same SimpleX protocol. [SimpleGo Distribution](https://github.com/IT-and-MORE-Systems/simplego-distribution) builds the install images.

```text
SimpleGo Provisioning --prepares and delivers--> phones and laptops

SimpleGo Messenger (phone)          --+
SimpleGo Desktop in SimpleGo OS     --+-- SimpleX protocol over Tor --> the customer's own relays
SimpleGo Phone                      --+

SimpleGo Distribution --builds--> install images
```

---

## One package with options

SimpleGo Messenger is built as one package with options. The rule: every function is switched on or off at installation, in the setup assistant or in [SimpleGo Provisioning](https://github.com/IT-and-MORE-Systems/simplego-provisioning). Anything switched on can be switched off later in the settings with one simple switch; what the admin tool fixes, the user cannot switch on.

The options: groups, channels, the SimpleX and Flux servers, own relays, Tor, the calculator that opens the messenger, calls, files, voice messages.

**Status in 0.1.0-alpha:** the app ships with the secure defaults. It uses only the relays built in for the customer, only over Tor; the SimpleX and Flux servers are off; channels and calls are off. Groups are on in the Android app and off on the desktop. Groups and the Vault can be switched off under Settings, Apps; the other switches arrive in the next alpha versions.

---

## Prepared for organisations

*In preparation.* The admin tool prepares a family, a law firm or a medical practice before handover: the devices are already connected, the groups are created and the directory is filled. There are no phone numbers and no address books, and after the handover our side keeps nothing of the customer's contacts.

---

## Security stack

| Layer | What SimpleGo Messenger uses | What it is for |
|:------|:-----------------------------|:---------------|
| **End-to-end encryption** | The SimpleX double ratchet; direct chats also use a post-quantum key exchange | Only the people in a chat can read its messages and files. |
| **Relays** | SMP relays for messages, XFTP relays for files, with one-way message queues and no user identifiers | The relays pass on encrypted data; there is no user identifier for them to link conversations by. |
| **Servers** | Only the relays built into the app at build time; every preset operator is off; the list is applied and checked on every start of the chat | The app's own message queues and files are only on the customer's relays. |
| **Network** | Tor through a SOCKS proxy on the phone (`localhost:9050`), `.onion` hosts required, network mode "Tor only" stored and locked | Relays and the network do not see the IP address of the phone. |
| **On the phone** | Opens through a working calculator, the Incognito App; unlock code stored as an Argon2id hash in a record encrypted with a key of the Android Keystore; lock on leaving the app and on screen off; notifications without content | Someone holding the phone sees a calculator, not a messenger. |
| **Device check** | Android key attestation against Google's attestation roots and the published GrapheneOS verified boot keys | The security centre shows whether the phone runs a verified GrapheneOS with a locked bootloader. |

What each layer does and does not protect against is described in [docs/SECURITY_MODEL.md](docs/SECURITY_MODEL.md).

---

## Use cases

- A family, a law firm or a medical practice that wants its conversations only on its own relays, without phone numbers.
- People who carry a phone that others may pick up or look at, and who do not want a messenger to be visible on it.
- Phones with GrapheneOS on Google Pixel hardware, where the security centre can check the device; laptops with SimpleGo OS.

---

## Getting started

SimpleGo Messenger is in alpha. Phones are prepared and delivered by IT & MORE Systems; there is no public download yet.

### Build from source

Requirements: JDK 17, the Android SDK, and the submodules of this repository (`git submodule update --init`).

1. **Native libraries.** The core is a native library that is not in the repository. Put `libsimplex.so` and `libsupport.so` for arm64-v8a into `apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a/`. They are built from the core of this repository with nix, as `scripts/android/build-android.sh` does (the flake outputs `aarch64-android:lib:simplex-chat` and `aarch64-android:lib:support`).
2. **Servers.** The relays of the app are built in from a file in a folder outside the repository; without it the build stops. Use your own SMP and XFTP servers, reachable as v3 `.onion` addresses. The values below are fake and only show the format:

   `servers.txt`, at least one `smp://` and one `xftp://` line:

   ```text
   # scheme://<server fingerprint, 43 characters>:<password>@<v3 onion host>[,<second onion host>][:<port>]
   smp://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:example-password@exampleexampleexampleexampleexampleexampleexampleexample.onion
   xftp://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:example-password@exampleexampleexampleexampleexampleexampleexampleexample.onion:443
   ```

   There is no built-in support address: a support contact comes only with an activation file of the customer.

   Empty lines and lines starting with `#` are ignored. Details are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md#the-servers-folder).
3. **`apps/multiplatform/local.properties`** (git-ignored, never committed):

   | Key | Value |
   |:----|:------|
   | `sdk.dir` | path of the Android SDK |
   | `simplego.secretsDir` | path of the folder with `servers.txt` |
   | `simplego.applicationId` | optional; the application id of the app, default `dev.simplego.messenger` |

4. **Build** a test APK (`staging`: not debuggable, signed with the local debug key):

   ```bash
   cd apps/multiplatform
   ./gradlew --max-workers=1 :android:assembleFossStaging
   ```

   On Windows use `gradlew.bat`. Gradle needs JDK 17 (`JAVA_HOME`).
5. **Install and activate.** A build of your own has no activation yet, and without one the app stays a calculator. What you need to get in today: your own relays with v3 onion addresses (step 2), and [Orbot](https://orbot.app/) on the phone, because the app connects only through Tor.

   Install the APK over adb and store an activation code of your own. It is a calculation of two numbers of six digits with `+`, `-`, `*` or `/`; choose the numbers yourself and keep them:

   ```bash
   adb install android/build/outputs/apk/foss/staging/android-foss-arm64-v8a-staging.apk
   adb shell content call --uri content://dev.simplego.messenger.activation --method activate --arg 314159+265358
   ```

   If you set `simplego.applicationId`, use it in place of `dev.simplego.messenger`. The answer is `result=ok`; only the adb shell and root can call this provider. Then open the app on the phone, it is a calculator, type your calculation and press `=`: the setup assistant starts, in English with German one tap away. There you choose your name and your personal calculation, which opens the messenger from then on.

Further commands, the tests and the desktop build are in [docs/DEVELOPMENT.md](docs/DEVELOPMENT.md).

---

## Documentation

| Resource | Link |
|:---------|:-----|
| Architecture and the place in the suite | [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) |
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
| Material Symbols icons | Apache License 2.0 |
| Fonts Space Grotesk and Inter | SIL Open Font License 1.1 |
| "SimpleGo", the SimpleGo mark and wordmark | Trademarks of IT & MORE Systems, not licensed under the AGPL-3.0; a modified version must use its own name and logo (see [docs/TRADEMARK.md](docs/TRADEMARK.md)) |

Every third-party component is listed in [docs/LEGAL.md](docs/LEGAL.md).

## Acknowledgments

[SimpleX Chat](https://github.com/simplex-chat/simplex-chat) (the app and core this messenger is built on) - [The Tor Project](https://www.torproject.org/) (anonymous networking) - [GrapheneOS](https://grapheneos.org/) (the calculator app and the verified boot keys of the device check) - [Material Symbols](https://github.com/google/material-design-icons) (icons) - [argon2kt](https://github.com/lambdapioneer/argon2kt) (Argon2id on Android) - [Space Grotesk](https://github.com/floriankarsten/space-grotesk) and [Inter](https://github.com/rsms/inter) (fonts)

---

<p align="center">
  <i>SimpleGo is an independent open-source project by IT and More Systems, Recklinghausen, Germany.</i><br>
  <i>SimpleGo uses the open-source SimpleX Messaging Protocol (AGPL-3.0) for interoperable message delivery and Tor for anonymous networking.</i><br>
  <i>It is not affiliated with or endorsed by any third party. See <a href="docs/DISCLAIMER.md">docs/DISCLAIMER.md</a> for full legal notices.</i>
</p>
