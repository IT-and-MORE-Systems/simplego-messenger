# Development

*Part of the [SimpleGo security suite](../README.md#the-simplego-security-suite): SimpleGo Messenger, Desktop, OS, Phone, hardware client, Provisioning and Distribution.*

How to build and test SimpleGo Messenger.

---

## Repository layout

| Path | Content |
|:-----|:--------|
| `apps/multiplatform/` | The Android and desktop apps (Gradle, Kotlin, Compose Multiplatform) |
| `apps/multiplatform/android/` | Android application and the SimpleGo modules |
| `apps/multiplatform/calculator/` | The calculator library module |
| `apps/multiplatform/common/` | Shared code (`commonMain`, `androidMain`, `desktopMain`) and its tests |
| `apps/multiplatform/desktop/` | Desktop entry point and packaging |
| `apps/multiplatform/buildSrc/` | Build logic: built-in servers, test switches |
| `src/`, `simplex-chat.cabal`, `cabal.project`, `flake.nix` | The SimpleX core in Haskell (unchanged from SimpleX Chat 7.1.4) |
| `scripts/android/`, `scripts/desktop/`, `scripts/nix/` | Build scripts of the native core libraries |

---

## Android

### Prerequisites

- JDK 17 (`JAVA_HOME`). Newer JDKs cannot run Gradle 8.12.
- The Android SDK.
- The submodules: `git submodule update --init` (`apps/multiplatform/external/nanohttpd`).
- The native core libraries `libsimplex.so` and `libsupport.so` for arm64-v8a in `apps/multiplatform/common/src/commonMain/cpp/android/libs/arm64-v8a/` (git-ignored). They are built from the core with nix, as `scripts/android/build-android.sh` does (flake outputs `aarch64-android:lib:simplex-chat` and `aarch64-android:lib:support`).

### Local configuration

`apps/multiplatform/local.properties` is git-ignored and must never be committed.

| Key | Required | Value |
|:----|:---------|:------|
| `sdk.dir` | yes | path of the Android SDK |
| `simplego.secretsDir` | yes | folder outside the repository with `servers.txt` and `support-address.txt`, see below |
| `simplego.applicationId` | no | application id, default `dev.simplego.messenger`; the provider authorities follow it |
| `simplego.allowScreenCapture` | no | `true` lets the calculator and the setup be captured, for test recordings; debug and staging builds only |
| `simplego.failServerCheck` | no | `true` fails every server check after a chat start, `once` only the first one in a new app process; debug and staging builds only |

A build that includes a release variant fails while one of the two test switches is on.

### The servers folder

The folder named by `simplego.secretsDir` holds the servers the app is built for. `buildSrc` reads it on every build and writes the servers into a generated source in the build directory; nothing of it goes into the repository. An error names the file, the line and the reason, never the content of the line. The example values below are fake and only show the format.

**`servers.txt`**: one server per line, at least one `smp://` (messages) and one `xftp://` (files) server, no line twice.

```text
# scheme://<server fingerprint>:<password>@<host>[,<second host>][:<port>]
smp://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:example-password@exampleexampleexampleexampleexampleexampleexampleexample.onion
xftp://AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA:example-password@exampleexampleexampleexampleexampleexampleexampleexample.onion:443
```

| Part | Rule |
|:-----|:-----|
| fingerprint | the SHA-256 fingerprint of the server's CA certificate, base64url, 43 characters (with or without `=`) |
| password | the server password; not empty, no `/` |
| host | a v3 `.onion` address (56 characters before `.onion`); one or two hosts separated by `,` |
| port | optional, 1 to 65535 |

**`support-address.txt`**: exactly one SimpleX contact address, starting with `simplex:/` or `https://` and containing `#`; after the setup the app sends a contact request to it. For example:

```text
simplex:/contact#/?v=2-7&smp=EXAMPLE-ONLY
```

In both files empty lines and lines starting with `#` are ignored, and only printable ASCII characters are allowed. The fake values above pass the checks of the build; an app built with them cannot connect.

### Build

From `apps/multiplatform` (on Windows `gradlew.bat`):

```bash
# Kotlin compile check of the Android flavors and the shared desktop code
./gradlew :android:compileFossDebugKotlin :android:compileGoogleDebugKotlin :common:compileKotlinDesktop

# Test APK: not debuggable, signed with the local debug key, arm64-v8a
./gradlew --max-workers=1 :android:assembleFossStaging
```

The APK is `android/build/outputs/apk/foss/staging/android-foss-arm64-v8a-staging.apk`. Install it with `adb install -r`; an install over an earlier build keeps the data if the application id and the signing key are the same.

Flavors: `foss` (default, without Google Play dependencies) and `google`. Build types: `debug`, `staging` (for device tests) and `release`.

### Tests

```bash
# Unit tests of the Android app (Robolectric) and of the shared code
./gradlew :android:testFossDebugUnitTest :common:desktopTest

# Tests of the build logic
./gradlew -p buildSrc test
```

---

## Desktop

The desktop app shares the code of `common/` (`:common:compileKotlinDesktop`). It is not packaged in version 0.1.0-alpha: packaging needs the desktop core libraries (built with `scripts/desktop/build-lib-linux.sh`).

The app shows `desktop.version_name` (0.1.0-alpha). The native installers carry `desktop.package_version` (1.0.0) instead, because Compose Desktop accepts only installer versions with a major number above 0.

---

## Core (Haskell)

The core is SimpleX Chat's and is not changed here; changes belong upstream. To build it:

- Toolchain: GHC 9.6.3 and cabal 3.10.2.0, as in `Dockerfile.build`.
- `cp scripts/cabal.project.local.linux cabal.project.local`
- The library as the desktop build uses it: `scripts/desktop/build-lib-linux.sh` (Linux x86_64).
- The terminal client and the tests: `cabal build --enable-tests`, then `cabal test simplex-chat-test`.

---

## Before a commit

- Conventional Commits, one module per commit (see CONTRIBUTING.md).
- No server or onion addresses of real servers, keys, passwords, keystores or `local.properties` in any file or commit message.
- Run the Kotlin compile check and the unit tests of the parts you changed.
