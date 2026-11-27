# Legal Information / Rechtliche Informationen

*Part of the [SimpleGo security suite](../README.md#the-simplego-security-suite): SimpleGo Messenger, Desktop, OS, Phone, hardware client, Provisioning and Distribution.*

SimpleGo Messenger - Legal Documentation Overview

---

## Legal Documents

| Document | Description |
|----------|-------------|
| [LICENSE](../LICENSE) | GNU AGPL-3.0, the licence of SimpleGo Messenger and of SimpleX Chat |
| [TRADEMARK.md](TRADEMARK.md) | Trademark information |
| [DISCLAIMER.md](DISCLAIMER.md) | Liability disclaimer |
| [apps/multiplatform/android/THIRD_PARTY_NOTICES.md](../apps/multiplatform/android/THIRD_PARTY_NOTICES.md) | The third-party code and resources of the Android app and what was changed in them |
| [assets/ASSETS_LICENSE.md](../assets/ASSETS_LICENSE.md) | SimpleX Chat Ltd's licence notice for its graphic assets |
| [PRIVACY.md](../PRIVACY.md) | SimpleX Chat's privacy policy and conditions of use. The core embeds this file at build time as the usage conditions text of its server operators (`src/Simplex/Chat/Operators.hs`). It is SimpleX Chat Ltd's text, not a policy of SimpleGo; SimpleGo Messenger turns every SimpleX operator off and accepts no operator conditions. |

---

## Upstream project

SimpleGo Messenger is a fork of [SimpleX Chat](https://github.com/simplex-chat/simplex-chat), release 7.1.4, by SimpleX Chat Ltd, licensed under the GNU AGPL-3.0. The core (`src/`), the SimpleX Messaging Protocol library [simplexmq](https://github.com/simplex-chat/simplexmq) and most of the Kotlin app code are SimpleX Chat's.

### Graphic assets of SimpleX Chat

SimpleX Chat Ltd states in [assets/ASSETS_LICENSE.md](../assets/ASSETS_LICENSE.md) that its graphic assets in this repository, including illustrations, images, icons, visual designs and screenshots such as the snapshot images of the tests, are not licensed under the AGPL-3.0 and may be used only as part of the unmodified SimpleX Chat application. SimpleGo Messenger does not use the folder `assets/` in its build (the optional Gradle property `simplex.assets.dir` is not set). The SimpleX artwork and screenshots have been removed or replaced by our own or by Material Symbols; the graphics that remain from the upstream repository are Material Symbols icons (listed below). The notice is kept as SimpleX Chat's statement about its assets.

---

## Third-party software

### SimpleGo additions to the Android app

| Component | License | Source |
|-----------|---------|--------|
| GrapheneOS ExactCalculator (fork of the AOSP calculator), module `calculator` | Apache License 2.0 | https://github.com/GrapheneOS/platform_packages_apps_ExactCalculator |
| crcalc (`com.hp.creals`), part of the calculator | Apache License 2.0, with the Silicon Graphics and Hewlett-Packard notices | https://github.com/GrapheneOS/platform_packages_apps_ExactCalculator (`crcalc/`) |
| argon2kt, with the Argon2 reference implementation | MIT (argon2kt); CC0 1.0 or Apache License 2.0 (Argon2) | https://github.com/lambdapioneer/argon2kt |
| Google hardware attestation root certificates (`res/raw/google_root_*.pem`) | Public certificates published by Google | https://developer.android.com/privacy-and-security/security-key-attestation |
| GrapheneOS verified boot key fingerprints (`res/raw/grapheneos_verified_boot_keys.txt`) | Public fingerprints published by GrapheneOS | https://grapheneos.org/articles/attestation-compatibility-guide |
| Sample attestation chains of the tests (`src/test/resources/attestation/`) | Apache License 2.0 | https://github.com/android/keyattestation |
| Bouncy Castle (tests only) | MIT (Bouncy Castle licence) | https://www.bouncycastle.org/ |

### Fonts

| Font | License | Source |
|------|---------|--------|
| Space Grotesk | SIL Open Font License 1.1 | https://github.com/floriankarsten/space-grotesk |
| Inter | SIL Open Font License 1.1 | https://github.com/rsms/inter |

### Graphics

| Graphics | License | Source |
|----------|---------|--------|
| Material Symbols: the `ic_*.svg` icons of `apps/multiplatform/common/src/commonMain/moko-resources/images` drawn on the 960-unit Material grid, `android/src/main/res/drawable/ic_lock.xml`, and the icons in `packages/simplex-chat-webrtc/src/desktop/images`. Taken from the repository (style Rounded) for SimpleGo: `ic_heart` (favorite, filled; path filled red), `ic_double_check` (done_all), `ic_radiowaves_up_forward_1_bar` to `_4_bar` (network_wifi_1_bar, _2_bar, _3_bar, network_wifi), `ic_bolt_off` (flash_off), `ic_chevron_right_2` (keyboard_double_arrow_right), `ic_work_filled_padded` (work, filled) | Apache License 2.0 | https://github.com/google/material-design-icons |
| Calculator resources (`apps/multiplatform/calculator/src/main/res`) and the launcher and notification icons derived from them (`android/src/main/res/*/calc_*`) | Apache License 2.0 | https://github.com/GrapheneOS/platform_packages_apps_ExactCalculator |
| SimpleGo mark and wordmark (`simplego_mark_gold.svg`, `simplego_wordmark.svg`) and the images rendered from the mark (`ic_simplego*.svg`, `icon_foreground_common@4x.png`, `decentralized*.png`, `distribute/simplego.*`) | Trademarks of IT & MORE Systems, not licensed under the AGPL-3.0 (see [TRADEMARK.md](TRADEMARK.md)) | this repository |
| README banner (`.github/assets/simplego_messenger_banner.png`, 1200 x 300) with the SimpleGo mark and wordmark | Trademarks of IT & MORE Systems, all rights reserved, not licensed under the AGPL-3.0 (see [TRADEMARK.md](TRADEMARK.md)) | this repository |

| Wallpaper patterns (`wallpaper_rings`, `_dots`, `_waves`, `_circuit`, `_hexagons`, `_stars`, `@4x.png`) | AGPL-3.0, with the code | this repository |

The Flux logos that SimpleX Chat ships for its preset operator Flux are not included: they are a third-party trademark without a licence. The app shows that operator by its name.

### SimpleGo name, mark and wordmark

"SimpleGo", the SimpleGo mark and the SimpleGo wordmark are trademarks of IT & MORE Systems. They are not licensed under the AGPL-3.0; the code is. Whoever distributes a modified version must use their own name and logo.

### Native libraries in the core (`libsimplex`)

Found in the Android `libsimplex.so` of this version:

| Component | License | Source |
|-----------|---------|--------|
| SQLCipher (through `direct-sqlcipher`) | BSD-3-Clause | https://github.com/sqlcipher/sqlcipher |
| OpenSSL 3.0 (libcrypto) | Apache License 2.0 | https://github.com/openssl/openssl |
| GMP (big integers of the GHC runtime) | LGPL-3.0-or-later or GPL-2.0-or-later | https://gmplib.org/ |
| libffi | MIT | https://github.com/libffi/libffi |
| zstd | BSD-3-Clause or GPL-2.0 | https://github.com/facebook/zstd |
| zlib | zlib License | https://zlib.net/ |
| GHC runtime system and base libraries | BSD-3-Clause | https://gitlab.haskell.org/ghc/ghc |

### Java and Kotlin libraries

Every library in the runtime classpath of the Android app (`fossStagingRuntimeClasspath`) and of the desktop app (`jvmRuntimeClasspath`), with the licence declared in its published POM.

| Library | Version | License | Used by | Source |
|---------|---------|---------|---------|--------|
| `androidx.activity:activity` | 1.9.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/activity#1.9.1 |
| `androidx.activity:activity-compose` | 1.9.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/activity#1.9.1 |
| `androidx.activity:activity-ktx` | 1.9.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/activity#1.9.1 |
| `androidx.annotation:annotation` | 1.9.1 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/annotation#1.9.1 |
| `androidx.annotation:annotation-experimental` | 1.4.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/annotation#1.4.1 |
| `androidx.annotation:annotation-jvm` | 1.9.1 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/annotation#1.9.1 |
| `androidx.appcompat:appcompat` | 1.7.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/appcompat#1.7.0 |
| `androidx.appcompat:appcompat-resources` | 1.7.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/appcompat#1.7.0 |
| `androidx.arch.core:core-common` | 2.2.0 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/arch-core#2.2.0 |
| `androidx.arch.core:core-runtime` | 2.2.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/arch-core#2.2.0 |
| `androidx.autofill:autofill` | 1.0.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx |
| `androidx.biometric:biometric` | 1.2.0-alpha05 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/biometric#1.2.0-alpha05 |
| `androidx.camera:camera-camera2` | 1.5.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/camera#1.5.1 |
| `androidx.camera:camera-core` | 1.5.1 | Apache-2.0 and BSD | Android | https://developer.android.com/jetpack/androidx/releases/camera#1.5.1 |
| `androidx.camera:camera-lifecycle` | 1.5.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/camera#1.5.1 |
| `androidx.camera:camera-video` | 1.5.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/camera#1.5.1 |
| `androidx.camera:camera-view` | 1.5.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/camera#1.5.1 |
| `androidx.camera.featurecombinationquery:featurecombinationquery` | 1.5.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/camera-featurecombinationquery#1.5.1 |
| `androidx.cardview:cardview` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.collection:collection` | 1.5.0 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/collection#1.5.0 |
| `androidx.collection:collection-jvm` | 1.5.0 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/collection#1.5.0 |
| `androidx.collection:collection-ktx` | 1.5.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/collection#1.5.0 |
| `androidx.compose.animation:animation` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.8.2 |
| `androidx.compose.animation:animation-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.8.2 |
| `androidx.compose.animation:animation-core` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.8.2 |
| `androidx.compose.animation:animation-core-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-animation#1.8.2 |
| `androidx.compose.foundation:foundation` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.8.2 |
| `androidx.compose.foundation:foundation-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.8.2 |
| `androidx.compose.foundation:foundation-layout` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.8.2 |
| `androidx.compose.foundation:foundation-layout-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-foundation#1.8.2 |
| `androidx.compose.material:material` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.8.2 |
| `androidx.compose.material:material-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.8.2 |
| `androidx.compose.material:material-icons-core` | 1.7.6 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.7.6 |
| `androidx.compose.material:material-icons-core-android` | 1.7.6 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.7.6 |
| `androidx.compose.material:material-icons-extended` | 1.7.6 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.7.6 |
| `androidx.compose.material:material-icons-extended-android` | 1.7.6 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.7.6 |
| `androidx.compose.material:material-ripple` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.8.2 |
| `androidx.compose.material:material-ripple-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-material#1.8.2 |
| `androidx.compose.runtime:runtime` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.8.2 |
| `androidx.compose.runtime:runtime-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.8.2 |
| `androidx.compose.runtime:runtime-saveable` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.8.2 |
| `androidx.compose.runtime:runtime-saveable-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-runtime#1.8.2 |
| `androidx.compose.ui:ui` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-geometry` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-geometry-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-graphics` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-graphics-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-text` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-text-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-tooling-preview` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-tooling-preview-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-unit` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-unit-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-util` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.compose.ui:ui-util-android` | 1.8.2 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/compose-ui#1.8.2 |
| `androidx.concurrent:concurrent-futures` | 1.1.0 | Apache-2.0 | Android | https://developer.android.com/topic/libraries/architecture/index.html |
| `androidx.concurrent:concurrent-futures-ktx` | 1.1.0 | Apache-2.0 | Android | https://developer.android.com/topic/libraries/architecture/index.html |
| `androidx.constraintlayout:constraintlayout` | 2.1.4 | Apache-2.0 | Android | http://tools.android.com |
| `androidx.constraintlayout:constraintlayout-core` | 1.0.4 | Apache-2.0 | Android | http://tools.android.com |
| `androidx.coordinatorlayout:coordinatorlayout` | 1.1.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx |
| `androidx.core:core` | 1.13.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/core#1.13.1 |
| `androidx.core:core-ktx` | 1.13.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/core#1.13.1 |
| `androidx.cursoradapter:cursoradapter` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.customview:customview` | 1.1.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx |
| `androidx.customview:customview-poolingcontainer` | 1.0.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/customview#1.0.0 |
| `androidx.documentfile:documentfile` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.drawerlayout:drawerlayout` | 1.1.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx |
| `androidx.dynamicanimation:dynamicanimation` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.emoji2:emoji2` | 1.4.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/emoji2#1.4.0 |
| `androidx.emoji2:emoji2-emojipicker` | 1.4.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/emoji2#1.4.0 |
| `androidx.emoji2:emoji2-views-helper` | 1.4.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/emoji2#1.4.0 |
| `androidx.exifinterface:exifinterface` | 1.3.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/exifinterface#1.3.7 |
| `androidx.fragment:fragment` | 1.5.4 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/fragment#1.5.4 |
| `androidx.fragment:fragment-ktx` | 1.5.4 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/fragment#1.5.4 |
| `androidx.graphics:graphics-path` | 1.0.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/graphics#1.0.1 |
| `androidx.gridlayout:gridlayout` | 1.1.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/gridlayout#1.1.0 |
| `androidx.interpolator:interpolator` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.legacy:legacy-support-core-utils` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.lifecycle:lifecycle-common` | 2.8.5 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.5 |
| `androidx.lifecycle:lifecycle-common-java8` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-common-jvm` | 2.8.5 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.5 |
| `androidx.lifecycle:lifecycle-livedata` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-livedata-core` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-livedata-core-ktx` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-process` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-runtime` | 2.8.5 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.5 |
| `androidx.lifecycle:lifecycle-runtime-android` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-runtime-compose` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-runtime-compose-android` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-runtime-desktop` | 2.8.5 | Apache-2.0 | desktop | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.5 |
| `androidx.lifecycle:lifecycle-runtime-ktx` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-runtime-ktx-android` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-service` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-viewmodel` | 2.8.5 | Apache-2.0 | Android, desktop | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.5 |
| `androidx.lifecycle:lifecycle-viewmodel-android` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-viewmodel-desktop` | 2.8.5 | Apache-2.0 | desktop | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.5 |
| `androidx.lifecycle:lifecycle-viewmodel-ktx` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.lifecycle:lifecycle-viewmodel-savedstate` | 2.8.7 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/lifecycle#2.8.7 |
| `androidx.loader:loader` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.localbroadcastmanager:localbroadcastmanager` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.media:media` | 1.6.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/media#1.6.0 |
| `androidx.navigation:navigation-common` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.navigation:navigation-common-ktx` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.navigation:navigation-fragment` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.navigation:navigation-fragment-ktx` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.navigation:navigation-runtime` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.navigation:navigation-runtime-ktx` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.navigation:navigation-ui` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.navigation:navigation-ui-ktx` | 2.5.3 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/navigation#2.5.3 |
| `androidx.print:print` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.profileinstaller:profileinstaller` | 1.4.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/profileinstaller#1.4.0 |
| `androidx.recyclerview:recyclerview` | 1.3.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/recyclerview#1.3.0 |
| `androidx.resourceinspection:resourceinspection-annotation` | 1.0.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/resourceinspection#1.0.1 |
| `androidx.room:room-common` | 2.5.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/room#2.5.0 |
| `androidx.room:room-ktx` | 2.5.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/room#2.5.0 |
| `androidx.room:room-runtime` | 2.5.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/room#2.5.0 |
| `androidx.savedstate:savedstate` | 1.2.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/savedstate#1.2.1 |
| `androidx.savedstate:savedstate-ktx` | 1.2.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/savedstate#1.2.1 |
| `androidx.slidingpanelayout:slidingpanelayout` | 1.2.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/slidingpanelayout#1.2.0 |
| `androidx.sqlite:sqlite` | 2.3.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/sqlite#2.3.0 |
| `androidx.sqlite:sqlite-framework` | 2.3.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/sqlite#2.3.0 |
| `androidx.startup:startup-runtime` | 1.1.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/startup#1.1.1 |
| `androidx.tracing:tracing` | 1.2.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/tracing#1.2.0 |
| `androidx.tracing:tracing-ktx` | 1.2.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/tracing#1.2.0 |
| `androidx.transition:transition` | 1.4.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/transition#1.4.1 |
| `androidx.vectordrawable:vectordrawable` | 1.1.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx |
| `androidx.vectordrawable:vectordrawable-animated` | 1.1.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx |
| `androidx.versionedparcelable:versionedparcelable` | 1.1.1 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.viewpager:viewpager` | 1.0.0 | Apache-2.0 | Android | http://developer.android.com/tools/extras/support-library.html |
| `androidx.viewpager2:viewpager2` | 1.0.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx |
| `androidx.webkit:webkit` | 1.11.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/webkit#1.11.0 |
| `androidx.window:window` | 1.0.0 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/window#1.0.0 |
| `androidx.work:work-multiprocess` | 2.9.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/work#2.9.1 |
| `androidx.work:work-runtime` | 2.9.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/work#2.9.1 |
| `androidx.work:work-runtime-ktx` | 2.9.1 | Apache-2.0 | Android | https://developer.android.com/jetpack/androidx/releases/work#2.9.1 |
| `com.charleskorn.kaml:kaml` | 0.59.0 | Apache-2.0 | Android, desktop | https://github.com/charleskorn/kaml |
| `com.charleskorn.kaml:kaml-jvm` | 0.59.0 | Apache-2.0 | Android, desktop | https://github.com/charleskorn/kaml |
| `com.github.Dansoftowner:jSystemThemeDetector` | 3.8 | not declared in its POM | desktop | https://github.com/Dansoftowner/jSystemThemeDetector |
| `com.github.ajalt.colormath:colormath` | 3.2.0 | MIT | Android, desktop | https://github.com/ajalt/colormath |
| `com.github.ajalt.colormath:colormath-jvm` | 3.2.0 | MIT | Android, desktop | https://github.com/ajalt/colormath |
| `com.github.oshi:oshi-core` | 6.4.13 | MIT | desktop | https://github.com/oshi/oshi |
| `com.godaddy.android.colorpicker:compose-color-picker-jvm` | 0.7.0 | MIT | Android, desktop | https://github.com/godaddy/compose-color-picker |
| `com.google.accompanist:accompanist-drawablepainter` | 0.32.0 | Apache-2.0 | Android | https://github.com/google/accompanist/ |
| `com.google.accompanist:accompanist-permissions` | 0.34.0 | Apache-2.0 | Android | https://github.com/google/accompanist/ |
| `com.google.android.exoplayer:exoplayer` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-common` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-container` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-core` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-dash` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-database` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-datasource` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-decoder` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-extractor` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-hls` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-rtsp` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-smoothstreaming` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.exoplayer:exoplayer-ui` | 2.19.1 | Apache-2.0 | Android | https://github.com/google/ExoPlayer |
| `com.google.android.material:material` | 1.8.0 | Apache-2.0 | Android | https://github.com/material-components/material-components-android |
| `com.google.auto.value:auto-value-annotations` | 1.6.3 | Apache-2.0 | Android | http://github.com/google/auto |
| `com.google.code.findbugs:jsr305` | 3.0.2 | Apache-2.0 | Android | http://findbugs.sourceforge.net/ |
| `com.google.errorprone:error_prone_annotations` | 2.15.0 | Apache-2.0 | Android | https://central.sonatype.com/artifact/com.google.errorprone/error_prone_annotations |
| `com.google.guava:failureaccess` | 1.0.1 | Apache-2.0 | Android | https://github.com/google/guava |
| `com.google.guava:guava` | 31.1-android | Apache-2.0 | Android | https://github.com/google/guava |
| `com.google.guava:listenablefuture` | 9999.0-empty-to-avoid-conflict-with-guava | Apache-2.0 | Android | https://github.com/google/guava |
| `com.google.j2objc:j2objc-annotations` | 1.3 | Apache-2.0 | Android | https://github.com/google/j2objc/ |
| `com.google.protobuf:protobuf-java` | 3.23.2 | BSD-3-Clause | Android, desktop | https://developers.google.com/protocol-buffers/ |
| `com.ibm.icu:icu4j` | 73.1 | Unicode-3.0 (ICU) | desktop | https://icu.unicode.org/ |
| `com.jakewharton:process-phoenix` | 3.0.0 | Apache-2.0 | Android | https://github.com/JakeWharton/ProcessPhoenix/ |
| `com.lambdapioneer.argon2kt:argon2kt` | 1.6.0 | MIT | Android | https://github.com/lambdapioneer/argon2kt |
| `com.mikepenz:multiplatform-markdown-renderer` | 0.34.0 | Apache-2.0 | Android, desktop | https://github.com/mikepenz/multiplatform-markdown-renderer |
| `com.mikepenz:multiplatform-markdown-renderer-android` | 0.34.0 | Apache-2.0 | Android | https://github.com/mikepenz/multiplatform-markdown-renderer |
| `com.mikepenz:multiplatform-markdown-renderer-jvm` | 0.34.0 | Apache-2.0 | desktop | https://github.com/mikepenz/multiplatform-markdown-renderer |
| `com.mikepenz:multiplatform-markdown-renderer-m2` | 0.34.0 | Apache-2.0 | Android, desktop | https://github.com/mikepenz/multiplatform-markdown-renderer |
| `com.mikepenz:multiplatform-markdown-renderer-m2-android` | 0.34.0 | Apache-2.0 | Android | https://github.com/mikepenz/multiplatform-markdown-renderer |
| `com.mikepenz:multiplatform-markdown-renderer-m2-jvm` | 0.34.0 | Apache-2.0 | desktop | https://github.com/mikepenz/multiplatform-markdown-renderer |
| `com.russhwolf:multiplatform-settings` | 1.1.1 | Apache-2.0 | Android, desktop | https://github.com/russhwolf/multiplatform-settings |
| `com.russhwolf:multiplatform-settings-android` | 1.1.1 | Apache-2.0 | Android | https://github.com/russhwolf/multiplatform-settings |
| `com.russhwolf:multiplatform-settings-jvm` | 1.1.1 | Apache-2.0 | desktop | https://github.com/russhwolf/multiplatform-settings |
| `com.squareup.okhttp3:okhttp` | 4.12.0 | Apache-2.0 | Android, desktop | https://square.github.io/okhttp/ |
| `com.squareup.okio:okio` | 3.9.0 | Apache-2.0 | Android, desktop | https://github.com/square/okio/ |
| `com.squareup.okio:okio-jvm` | 3.9.0 | Apache-2.0 | Android, desktop | https://github.com/square/okio/ |
| `com.sshtools:two-slices` | 0.9.1 | Apache-2.0 | desktop | https://github.com/sshtools/two-slices |
| `commons-io:commons-io` | 2.13.0 | Apache-2.0 | Android, desktop | https://commons.apache.org/proper/commons-io/ |
| `commons-logging:commons-logging` | 1.0.4 | Apache-2.0 | desktop | http://jakarta.apache.org/commons/logging/ |
| `de.jangassen:jfa` | 1.2.0 | Apache-2.0 | desktop | https://github.com/0x4a616e/jfa |
| `dev.icerock.moko:graphics` | 0.10.2 | Apache-2.0 | Android, desktop | https://github.com/icerockdev/moko-graphics |
| `dev.icerock.moko:graphics-android` | 0.10.2 | Apache-2.0 | Android | https://github.com/icerockdev/moko-graphics |
| `dev.icerock.moko:graphics-jvm` | 0.10.2 | Apache-2.0 | desktop | https://github.com/icerockdev/moko-graphics |
| `dev.icerock.moko:resources` | 0.27.1 | Apache-2.0 | Android, desktop | https://github.com/icerockdev/moko-resources |
| `dev.icerock.moko:resources-android` | 0.27.1 | Apache-2.0 | Android | https://github.com/icerockdev/moko-resources |
| `dev.icerock.moko:resources-compose` | 0.27.1 | Apache-2.0 | Android, desktop | https://github.com/icerockdev/moko-resources |
| `dev.icerock.moko:resources-compose-android` | 0.27.1 | Apache-2.0 | Android | https://github.com/icerockdev/moko-resources |
| `dev.icerock.moko:resources-compose-jvm` | 0.27.1 | Apache-2.0 | desktop | https://github.com/icerockdev/moko-resources |
| `dev.icerock.moko:resources-jvm` | 0.27.1 | Apache-2.0 | desktop | https://github.com/icerockdev/moko-resources |
| `io.coil-kt:coil` | 2.6.0 | Apache-2.0 | Android | https://github.com/coil-kt/coil |
| `io.coil-kt:coil-base` | 2.6.0 | Apache-2.0 | Android | https://github.com/coil-kt/coil |
| `io.coil-kt:coil-compose` | 2.6.0 | Apache-2.0 | Android | https://github.com/coil-kt/coil |
| `io.coil-kt:coil-compose-base` | 2.6.0 | Apache-2.0 | Android | https://github.com/coil-kt/coil |
| `io.coil-kt:coil-gif` | 2.6.0 | Apache-2.0 | Android | https://github.com/coil-kt/coil |
| `io.github.g00fy2:versioncompare` | 1.4.1 | Apache-2.0 | desktop | https://github.com/G00fY2/version-compare |
| `it.krzeminski:snakeyaml-engine-kmp` | 2.7.5 | Apache-2.0 | Android, desktop | https://github.com/krzema12/snakeyaml-engine-kmp/ |
| `it.krzeminski:snakeyaml-engine-kmp-jvm` | 2.7.5 | Apache-2.0 | Android, desktop | https://github.com/krzema12/snakeyaml-engine-kmp/ |
| `net.java.dev.jna:jna` | 5.14.0 | LGPL-2.1-or-later or Apache-2.0 | desktop | https://github.com/java-native-access/jna |
| `net.java.dev.jna:jna-jpms` | 5.14.0 | LGPL-2.1-or-later or Apache-2.0 | desktop | https://github.com/java-native-access/jna |
| `net.java.dev.jna:jna-platform` | 5.14.0 | LGPL-2.1-or-later or Apache-2.0 | desktop | https://github.com/java-native-access/jna |
| `net.java.dev.jna:jna-platform-jpms` | 5.14.0 | LGPL-2.1-or-later or Apache-2.0 | desktop | https://github.com/java-native-access/jna |
| `net.lingala.zip4j:zip4j` | 2.11.5 | Apache-2.0 | Android, desktop | https://github.com/srikanth-lingala/zip4j |
| `net.sf.trove4j:trove4j` | 3.0.3 | LGPL-2.1 | Android, desktop | http://trove4j.sf.net |
| `net.thauvin.erik.urlencoder:urlencoder-lib` | 1.5.0 | Apache-2.0 | Android, desktop | https://github.com/ethauvin/urlencoder |
| `net.thauvin.erik.urlencoder:urlencoder-lib-jvm` | 1.5.0 | Apache-2.0 | Android, desktop | https://github.com/ethauvin/urlencoder |
| `org.apache.commons:commons-compress` | 1.21 | Apache-2.0 | Android, desktop | https://commons.apache.org/proper/commons-compress/ |
| `org.apache.xmlgraphics:batik-anim` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-awt-util` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-bridge` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-codec` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-constants` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-css` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-dom` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-ext` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-gvt` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-i18n` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-parser` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-rasterizer` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-script` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-shared-resources` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-svg-dom` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-svggen` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-svgrasterizer` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-transcoder` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-util` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:batik-xml` | 1.17 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/batik/ |
| `org.apache.xmlgraphics:xmlgraphics-commons` | 2.9 | Apache-2.0 | desktop | http://xmlgraphics.apache.org/commons/ |
| `org.boofcv:boofcv-android` | 1.1.3 | Apache-2.0 | Android | https://boofcv.org |
| `org.boofcv:boofcv-core` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-feature` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-geo` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-io` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-ip` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-ip-multiview` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-learning` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-recognition` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-reconstruction` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-sfm` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.boofcv:boofcv-types` | 1.1.3 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.checkerframework:checker-qual` | 3.12.0 | MIT | Android | https://checkerframework.org |
| `org.ddogleg:ddogleg` | 0.23.2 | Apache-2.0 | Android, desktop | http://ddogleg.org |
| `org.deepboof:io` | 0.5.2 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.deepboof:learning` | 0.5.2 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.deepboof:main` | 0.5.2 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.deepboof:models` | 0.5.2 | Apache-2.0 | Android, desktop | https://boofcv.org |
| `org.ejml:ejml-cdense` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.ejml:ejml-core` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.ejml:ejml-ddense` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.ejml:ejml-dsparse` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.ejml:ejml-fdense` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.ejml:ejml-fsparse` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.ejml:ejml-simple` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.ejml:ejml-zdense` | 0.43.1 | Apache-2.0 | Android, desktop | http://ejml.org/ |
| `org.georegression:georegression` | 0.27.0 | Apache-2.0 | Android, desktop | http://georegression.org |
| `org.jetbrains:annotations` | 23.0.0 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/java-annotations |
| `org.jetbrains:markdown` | 0.7.3 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/markdown |
| `org.jetbrains:markdown-jvm` | 0.7.3 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/markdown |
| `org.jetbrains.androidx.lifecycle:lifecycle-common` | 2.8.4 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.androidx.lifecycle:lifecycle-runtime` | 2.8.4 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose` | 2.8.4 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.androidx.lifecycle:lifecycle-runtime-compose-desktop` | 2.8.4 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel` | 2.8.4 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.animation:animation` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.animation:animation-core` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.animation:animation-core-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.animation:animation-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.annotation-internal:annotation` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.collection-internal:collection` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.desktop:desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.desktop:desktop-jvm` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.desktop:desktop-jvm-windows-x64` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.foundation:foundation` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.foundation:foundation-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.foundation:foundation-layout` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.foundation:foundation-layout-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material-icons-core` | 1.7.3 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material-icons-core-desktop` | 1.7.3 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material-icons-extended` | 1.7.3 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material-icons-extended-desktop` | 1.7.3 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material-ripple` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.material:material-ripple-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.runtime:runtime` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.runtime:runtime-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.runtime:runtime-saveable` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.runtime:runtime-saveable-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-backhandler` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-backhandler-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-geometry` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-geometry-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-graphics` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-graphics-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-text` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-text-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-tooling-preview` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-tooling-preview-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-unit` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-unit-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-util` | 1.8.2 | Apache-2.0 | Android, desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.compose.ui:ui-util-desktop` | 1.8.2 | Apache-2.0 | desktop | https://github.com/JetBrains/compose-jb |
| `org.jetbrains.kotlin:kotlin-stdlib` | 2.1.21 | Apache-2.0 | Android, desktop | https://kotlinlang.org/ |
| `org.jetbrains.kotlin:kotlin-stdlib-common` | 2.1.20 | Apache-2.0 | Android | https://kotlinlang.org/ |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk7` | 2.1.21 | Apache-2.0 | Android, desktop | https://kotlinlang.org/ |
| `org.jetbrains.kotlin:kotlin-stdlib-jdk8` | 2.1.21 | Apache-2.0 | Android, desktop | https://kotlinlang.org/ |
| `org.jetbrains.kotlinx:atomicfu` | 0.23.2 | Apache-2.0 | desktop | https://github.com/Kotlin/kotlinx.atomicfu |
| `org.jetbrains.kotlinx:atomicfu-jvm` | 0.23.2 | Apache-2.0 | desktop | https://github.com/Kotlin/kotlinx.atomicfu |
| `org.jetbrains.kotlinx:kotlinx-collections-immutable` | 0.3.8 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.collections.immutable |
| `org.jetbrains.kotlinx:kotlinx-collections-immutable-jvm` | 0.3.8 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.collections.immutable |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.8.1 | Apache-2.0 | Android | https://github.com/Kotlin/kotlinx.coroutines |
| `org.jetbrains.kotlinx:kotlinx-coroutines-bom` | 1.8.0 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.coroutines |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core` | 1.8.0 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.coroutines |
| `org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm` | 1.8.0 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.coroutines |
| `org.jetbrains.kotlinx:kotlinx-coroutines-guava` | 1.8.1 | Apache-2.0 | Android | https://github.com/Kotlin/kotlinx.coroutines |
| `org.jetbrains.kotlinx:kotlinx-coroutines-swing` | 1.8.0 | Apache-2.0 | desktop | https://github.com/Kotlin/kotlinx.coroutines |
| `org.jetbrains.kotlinx:kotlinx-datetime` | 0.5.0 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx-datetime |
| `org.jetbrains.kotlinx:kotlinx-datetime-jvm` | 0.5.0 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx-datetime |
| `org.jetbrains.kotlinx:kotlinx-serialization-bom` | 1.6.3 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.serialization |
| `org.jetbrains.kotlinx:kotlinx-serialization-core` | 1.6.3 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.serialization |
| `org.jetbrains.kotlinx:kotlinx-serialization-core-jvm` | 1.6.3 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.serialization |
| `org.jetbrains.kotlinx:kotlinx-serialization-json` | 1.6.3 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.serialization |
| `org.jetbrains.kotlinx:kotlinx-serialization-json-jvm` | 1.6.3 | Apache-2.0 | Android, desktop | https://github.com/Kotlin/kotlinx.serialization |
| `org.jetbrains.skiko:skiko` | 0.9.4.2 | Apache-2.0 | desktop | https://www.github.com/JetBrains/skiko |
| `org.jetbrains.skiko:skiko-awt` | 0.9.4.2 | Apache-2.0 | desktop | https://www.github.com/JetBrains/skiko |
| `org.jetbrains.skiko:skiko-awt-runtime-windows-x64` | 0.9.4.2 | Apache-2.0 | desktop | https://www.github.com/JetBrains/skiko |
| `org.jsoup:jsoup` | 1.17.2 | MIT | Android, desktop | https://jsoup.org/ |
| `org.jspecify:jspecify` | 1.0.0 | Apache-2.0 | Android | http://jspecify.org/ |
| `org.rauschig:jarchivelib` | 1.2.0 | Apache-2.0 | Android, desktop | http://rauschig.org/jarchivelib |
| `org.slf4j:slf4j-api` | 2.0.12 | MIT | desktop | http://www.slf4j.org |
| `org.slf4j:slf4j-simple` | 2.0.12 | MIT | desktop | http://www.slf4j.org |
| `org.yaml:snakeyaml` | 2.2 | Apache-2.0 | Android, desktop | https://bitbucket.org/snakeyaml/snakeyaml |
| `uk.co.caprica:vlcj` | 4.8.3 | GPL-3.0 | desktop | http://capricasoftware.co.uk/projects/vlcj |
| `uk.co.caprica:vlcj-natives` | 4.8.3 | GPL-3.0 | desktop | http://capricasoftware.co.uk/projects/vlcj |
| `xml-apis:xml-apis` | 1.4.01 | Apache-2.0, SAX and W3C | desktop | http://xml.apache.org/commons/components/external/ |
| `xml-apis:xml-apis-ext` | 1.3.04 | Apache-2.0 | desktop | http://xml.apache.org/commons/components/external/ |

`vlcj` (GPL-3.0, desktop only) plays media in the desktop app; GPL-3.0 code may be combined with AGPL-3.0 code (section 13 of both licences).

### Haskell packages of the core

Every package that the core library (`lib:simplex-chat`, built as `libsimplex`) depends on, directly or not, from the cabal build plan, with the licence in its package description. Git sources are the forks pinned in `cabal.project`.

| Package | Version | License | Source |
|---------|---------|---------|--------|
| Cabal | 3.10.1.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/Cabal-3.10.1.0 |
| Cabal-syntax | 3.10.1.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/Cabal-syntax-3.10.1.0 |
| JuicyPixels | 3.3.8 | BSD3 | https://hackage.haskell.org/package/JuicyPixels-3.3.8 |
| JuicyPixels-jpeg-turbo | 0.1.0.0 | BSD-3-Clause | https://github.com/simplex-chat/hs-jpeg-turbo.git @ d0a4d954038e |
| JuicyPixels-spng | 0.1.0.0 | BSD-3-Clause AND BSD-2-Clause AND libpng-2.0 AND MIT | https://github.com/simplex-chat/hs-jpeg-turbo.git @ d0a4d954038e |
| JuicyPixels-stbir | 0.1.0.0 | BSD-3-Clause AND (MIT OR Unlicense) | https://github.com/simplex-chat/JuicyPixels-stbir.git @ e0090e14f634 |
| OneTuple | 0.4.1.1 | BSD3 | https://hackage.haskell.org/package/OneTuple-0.4.1.1 |
| Only | 0.1 | BSD3 | https://hackage.haskell.org/package/Only-0.1 |
| QuickCheck | 2.14.3 | BSD3 | https://hackage.haskell.org/package/QuickCheck-2.14.3 |
| StateVar | 1.2.2 | BSD3 | https://hackage.haskell.org/package/StateVar-1.2.2 |
| aeson | 2.2.1.0 | BSD3 | https://github.com/simplex-chat/aeson.git @ aab7b5a14d6c |
| ansi-terminal | 0.11.5 | BSD3 | https://hackage.haskell.org/package/ansi-terminal-0.11.5 |
| ansi-terminal-types | 0.11.5 | BSD3 | https://hackage.haskell.org/package/ansi-terminal-types-0.11.5 |
| ansi-wl-pprint | 0.6.9 | BSD3 | https://hackage.haskell.org/package/ansi-wl-pprint-0.6.9 |
| appar | 0.1.8 | BSD3 | https://hackage.haskell.org/package/appar-0.1.8 |
| array | 0.5.5.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/array-0.5.5.0 |
| asn1-encoding | 0.9.6 | BSD3 | https://hackage.haskell.org/package/asn1-encoding-0.9.6 |
| asn1-parse | 0.9.5 | BSD3 | https://hackage.haskell.org/package/asn1-parse-0.9.5 |
| asn1-types | 0.3.4 | BSD3 | https://hackage.haskell.org/package/asn1-types-0.3.4 |
| assoc | 1.1 | BSD3 | https://hackage.haskell.org/package/assoc-1.1 |
| async | 2.2.5 | BSD3 | https://hackage.haskell.org/package/async-2.2.5 |
| attoparsec | 0.14.4 | BSD3 | https://hackage.haskell.org/package/attoparsec-0.14.4 |
| attoparsec-aeson | 2.2.0.1 | BSD3 | https://hackage.haskell.org/package/attoparsec-aeson-2.2.0.1 |
| auto-update | 0.1.6 | MIT | https://hackage.haskell.org/package/auto-update-0.1.6 |
| base | 4.18.1.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/base-4.18.1.0 |
| base-orphans | 0.9.1 | MIT | https://hackage.haskell.org/package/base-orphans-0.9.1 |
| base64-bytestring | 1.2.1.0 | BSD3 | https://hackage.haskell.org/package/base64-bytestring-1.2.1.0 |
| basement | 0.0.16 | BSD3 | https://hackage.haskell.org/package/basement-0.0.16 |
| bifunctors | 5.6.1 | BSD3 | https://hackage.haskell.org/package/bifunctors-5.6.1 |
| binary | 0.8.9.1 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/binary-0.8.9.1 |
| bitvec | 1.1.5.0 | BSD3 | https://hackage.haskell.org/package/bitvec-1.1.5.0 |
| blaze-builder | 0.4.2.3 | BSD3 | https://hackage.haskell.org/package/blaze-builder-0.4.2.3 |
| blaze-textual | 0.2.3.1 | BSD3 | https://hackage.haskell.org/package/blaze-textual-0.2.3.1 |
| byteorder | 1.0.4 | BSD3 | https://hackage.haskell.org/package/byteorder-1.0.4 |
| bytestring | 0.11.5.2 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/bytestring-0.11.5.2 |
| case-insensitive | 1.2.1.0 | BSD3 | https://hackage.haskell.org/package/case-insensitive-1.2.1.0 |
| cereal | 0.5.8.3 | BSD3 | https://hackage.haskell.org/package/cereal-0.5.8.3 |
| colour | 2.3.6 | MIT | https://hackage.haskell.org/package/colour-2.3.6 |
| comonad | 5.0.8 | BSD3 | https://hackage.haskell.org/package/comonad-5.0.8 |
| composition | 1.0.2.2 | BSD3 | https://hackage.haskell.org/package/composition-1.0.2.2 |
| conduit | 1.3.5 | MIT | https://hackage.haskell.org/package/conduit-1.3.5 |
| conduit-extra | 1.3.6 | MIT | https://hackage.haskell.org/package/conduit-extra-1.3.6 |
| constraints | 0.13.4 | BSD2 | https://hackage.haskell.org/package/constraints-0.13.4 |
| containers | 0.6.7 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/containers-0.6.7 |
| contravariant | 1.5.5 | BSD3 | https://hackage.haskell.org/package/contravariant-1.5.5 |
| cryptohash-md5 | 0.11.101.0 | BSD3 | https://hackage.haskell.org/package/cryptohash-md5-0.11.101.0 |
| cryptohash-sha1 | 0.11.101.0 | BSD3 | https://hackage.haskell.org/package/cryptohash-sha1-0.11.101.0 |
| crypton | 0.34 | BSD3 | https://hackage.haskell.org/package/crypton-0.34 |
| crypton-x509 | 1.7.6 | BSD3 | https://hackage.haskell.org/package/crypton-x509-1.7.6 |
| crypton-x509-store | 1.6.9 | BSD3 | https://hackage.haskell.org/package/crypton-x509-store-1.6.9 |
| crypton-x509-validation | 1.6.12 | BSD3 | https://hackage.haskell.org/package/crypton-x509-validation-1.6.12 |
| cryptostore | 0.3.0.1 | BSD3 | https://hackage.haskell.org/package/cryptostore-0.3.0.1 |
| data-default | 0.7.1.1 | BSD3 | https://hackage.haskell.org/package/data-default-0.7.1.1 |
| data-default-class | 0.1.2.0 | BSD3 | https://hackage.haskell.org/package/data-default-class-0.1.2.0 |
| data-default-instances-containers | 0.0.1 | BSD3 | https://hackage.haskell.org/package/data-default-instances-containers-0.0.1 |
| data-default-instances-dlist | 0.0.1 | BSD3 | https://hackage.haskell.org/package/data-default-instances-dlist-0.0.1 |
| data-default-instances-old-locale | 0.0.1 | BSD3 | https://hackage.haskell.org/package/data-default-instances-old-locale-0.0.1 |
| data-fix | 0.3.2 | BSD3 | https://hackage.haskell.org/package/data-fix-0.3.2 |
| deepseq | 1.4.8.1 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/deepseq-1.4.8.1 |
| digest | 0.0.1.3 | BSD3 | https://hackage.haskell.org/package/digest-0.0.1.3 |
| direct-sqlcipher | 2.3.28 | BSD3 | https://github.com/simplex-chat/direct-sqlcipher.git @ 2330df3dc8c4 |
| directory | 1.3.8.1 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/directory-1.3.8.1 |
| distributive | 0.6.2.1 | BSD3 | https://hackage.haskell.org/package/distributive-0.6.2.1 |
| dlist | 1.0 | BSD3 | https://hackage.haskell.org/package/dlist-1.0 |
| easy-file | 0.2.5 | BSD3 | https://hackage.haskell.org/package/easy-file-0.2.5 |
| email-validate | 2.3.2.19 | BSD3 | https://hackage.haskell.org/package/email-validate-2.3.2.19 |
| entropy | 0.4.1.10 | BSD3 | https://hackage.haskell.org/package/entropy-0.4.1.10 |
| exceptions | 0.10.7 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/exceptions-0.10.7 |
| fast-logger | 3.2.2 | BSD3 | https://hackage.haskell.org/package/fast-logger-3.2.2 |
| file-embed | 0.0.15.0 | BSD2 | https://hackage.haskell.org/package/file-embed-0.0.15.0 |
| filepath | 1.4.100.4 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/filepath-1.4.100.4 |
| generically | 0.1.1 | BSD3 | https://hackage.haskell.org/package/generically-0.1.1 |
| ghc-bignum | 1.3 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/ghc-bignum-1.3 |
| ghc-boot-th | 9.6.3 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/ghc-boot-th-9.6.3 |
| ghc-prim | 0.10.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/ghc-prim-0.10.0 |
| hashable | 1.4.3.0 | BSD3 | https://hackage.haskell.org/package/hashable-1.4.3.0 |
| hourglass | 0.2.12 | BSD3 | https://hackage.haskell.org/package/hourglass-0.2.12 |
| http-types | 0.12.4 | BSD-3-Clause | https://hackage.haskell.org/package/http-types-0.12.4 |
| http2 | 4.2.2 | BSD3 | https://hackage.haskell.org/package/http2-4.2.2 |
| indexed-traversable | 0.1.3 | BSD2 | https://hackage.haskell.org/package/indexed-traversable-0.1.3 |
| indexed-traversable-instances | 0.1.1.2 | BSD2 | https://hackage.haskell.org/package/indexed-traversable-instances-0.1.1.2 |
| integer-conversion | 0.1.0.1 | BSD-3-Clause | https://hackage.haskell.org/package/integer-conversion-0.1.0.1 |
| integer-gmp | 1.1 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/integer-gmp-1.1 |
| integer-logarithms | 1.0.3.1 | MIT | https://hackage.haskell.org/package/integer-logarithms-1.0.3.1 |
| iproute | 1.7.12 | BSD3 | https://hackage.haskell.org/package/iproute-1.7.12 |
| iso8601-time | 0.1.5 | MIT | https://hackage.haskell.org/package/iso8601-time-0.1.5 |
| jpeg-turbo | 0.1.0.0 | BSD-3-Clause AND IJG AND Zlib | https://github.com/simplex-chat/hs-jpeg-turbo.git @ d0a4d954038e |
| libyaml | 0.1.2 | BSD3 | https://hackage.haskell.org/package/libyaml-0.1.2 |
| lifted-base | 0.2.3.12 | BSD3 | https://hackage.haskell.org/package/lifted-base-0.2.3.12 |
| memory | 0.18.0 | BSD3 | https://hackage.haskell.org/package/memory-0.18.0 |
| monad-control | 1.0.3.1 | BSD3 | https://hackage.haskell.org/package/monad-control-1.0.3.1 |
| monad-logger | 0.3.40 | MIT | https://hackage.haskell.org/package/monad-logger-0.3.40 |
| monad-loops | 0.4.3 | PublicDomain | https://hackage.haskell.org/package/monad-loops-0.4.3 |
| mono-traversable | 1.0.15.3 | MIT | https://hackage.haskell.org/package/mono-traversable-1.0.15.3 |
| mtl | 2.3.1 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/mtl-2.3.1 |
| network | 3.1.4.0 | BSD3 | https://hackage.haskell.org/package/network-3.1.4.0 |
| network-byte-order | 0.1.7 | BSD3 | https://hackage.haskell.org/package/network-byte-order-0.1.7 |
| network-info | 0.2.1 | BSD3 | https://hackage.haskell.org/package/network-info-0.2.1 |
| network-transport | 0.5.6 | BSD3 | https://hackage.haskell.org/package/network-transport-0.5.6 |
| network-udp | 0.0.0 | BSD3 | https://hackage.haskell.org/package/network-udp-0.0.0 |
| network-uri | 2.6.4.2 | BSD3 | https://hackage.haskell.org/package/network-uri-2.6.4.2 |
| old-locale | 1.0.0.7 | BSD3 | https://hackage.haskell.org/package/old-locale-1.0.0.7 |
| old-time | 1.1.0.4 | BSD3 | https://hackage.haskell.org/package/old-time-1.1.0.4 |
| optparse-applicative | 0.16.1.0 | BSD3 | https://hackage.haskell.org/package/optparse-applicative-0.16.1.0 |
| parsec | 3.1.16.1 | BSD-2-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/parsec-3.1.16.1 |
| pem | 0.2.4 | BSD3 | https://hackage.haskell.org/package/pem-0.2.4 |
| pretty | 1.1.3.6 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/pretty-1.1.3.6 |
| prettyprinter | 1.7.1 | BSD2 | https://hackage.haskell.org/package/prettyprinter-1.7.1 |
| primitive | 0.8.0.0 | BSD3 | https://hackage.haskell.org/package/primitive-0.8.0.0 |
| process | 1.6.17.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/process-1.6.17.0 |
| psqueues | 0.2.8.0 | BSD3 | https://hackage.haskell.org/package/psqueues-0.2.8.0 |
| random | 1.2.1.1 | BSD3 | https://hackage.haskell.org/package/random-1.2.1.1 |
| record-hasfield | 1.0 | BSD3 | https://hackage.haskell.org/package/record-hasfield-1.0 |
| resourcet | 1.3.0 | BSD3 | https://hackage.haskell.org/package/resourcet-1.3.0 |
| rts | 1.0.2 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/rts-1.0.2 |
| safe-exceptions | 0.1.7.4 | MIT | https://hackage.haskell.org/package/safe-exceptions-0.1.7.4 |
| scientific | 0.3.7.0 | BSD3 | https://hackage.haskell.org/package/scientific-0.3.7.0 |
| semialign | 1.3 | BSD3 | https://hackage.haskell.org/package/semialign-1.3 |
| semigroupoids | 6.0.0.1 | BSD2 | https://hackage.haskell.org/package/semigroupoids-6.0.0.1 |
| simple-logger | 0.1.1 | MIT | https://hackage.haskell.org/package/simple-logger-0.1.1 |
| simplexmq | 7.1.0.18 | AGPL-3.0-only | https://github.com/simplex-chat/simplexmq.git @ fdbcb24d8646 |
| socks | 0.6.1 | BSD3 | https://github.com/simplex-chat/hs-socks.git @ a30cc7a79a08 |
| split | 0.2.4 | BSD3 | https://hackage.haskell.org/package/split-0.2.4 |
| splitmix | 0.1.0.5 | BSD3 | https://hackage.haskell.org/package/splitmix-0.1.0.5 |
| sqlcipher-simple | 0.4.18.1 | BSD3 | https://github.com/simplex-chat/sqlcipher-simple.git @ a46bd361a193 |
| stm | 2.5.1.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/stm-2.5.1.0 |
| stm-chans | 3.0.0.9 | BSD-3-Clause | https://hackage.haskell.org/package/stm-chans-3.0.0.9 |
| streaming-commons | 0.2.2.6 | MIT | https://hackage.haskell.org/package/streaming-commons-0.2.2.6 |
| strict | 0.5 | BSD3 | https://hackage.haskell.org/package/strict-0.5 |
| tagged | 0.8.8 | BSD3 | https://hackage.haskell.org/package/tagged-0.8.8 |
| template-haskell | 2.20.0.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/template-haskell-2.20.0.0 |
| terminal | 0.2.0.0 | BSD3 | https://github.com/simplex-chat/haskell-terminal.git @ f708b00009b5 |
| text | 2.0.2 | BSD-2-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/text-2.0.2 |
| text-iso8601 | 0.1 | BSD3 | https://hackage.haskell.org/package/text-iso8601-0.1 |
| text-short | 0.1.5 | BSD3 | https://hackage.haskell.org/package/text-short-0.1.5 |
| th-abstraction | 0.6.0.0 | ISC | https://hackage.haskell.org/package/th-abstraction-0.6.0.0 |
| th-compat | 0.1.4 | BSD3 | https://hackage.haskell.org/package/th-compat-0.1.4 |
| th-lift | 0.8.4 | BSD3 | https://hackage.haskell.org/package/th-lift-0.8.4 |
| th-lift-instances | 0.1.20 | BSD3 | https://hackage.haskell.org/package/th-lift-instances-0.1.20 |
| these | 1.2 | BSD3 | https://hackage.haskell.org/package/these-1.2 |
| time | 1.12.2 | BSD-2-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/time-1.12.2 |
| time-compat | 1.9.6.1 | BSD3 | https://hackage.haskell.org/package/time-compat-1.9.6.1 |
| time-manager | 0.0.1 | MIT | https://hackage.haskell.org/package/time-manager-0.0.1 |
| tls | 1.9.0 | BSD3 | https://hackage.haskell.org/package/tls-1.9.0 |
| transformers | 0.6.1.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/transformers-0.6.1.0 |
| transformers-base | 0.4.6 | BSD3 | https://hackage.haskell.org/package/transformers-base-0.4.6 |
| transformers-compat | 0.7.2 | BSD3 | https://hackage.haskell.org/package/transformers-compat-0.7.2 |
| type-equality | 1 | BSD3 | https://hackage.haskell.org/package/type-equality-1 |
| typed-process | 0.2.11.1 | MIT | https://hackage.haskell.org/package/typed-process-0.2.11.1 |
| unix | 2.8.1.0 | BSD-3-Clause | part of GHC 9.6.3, https://hackage.haskell.org/package/unix-2.8.1.0 |
| unix-compat | 0.7.1 | BSD3 | https://hackage.haskell.org/package/unix-compat-0.7.1 |
| unix-time | 0.4.11 | BSD3 | https://hackage.haskell.org/package/unix-time-0.4.11 |
| unliftio | 0.2.25.0 | MIT | https://hackage.haskell.org/package/unliftio-0.2.25.0 |
| unliftio-core | 0.2.1.0 | MIT | https://hackage.haskell.org/package/unliftio-core-0.2.1.0 |
| unordered-containers | 0.2.19.1 | BSD3 | https://hackage.haskell.org/package/unordered-containers-0.2.19.1 |
| uri-bytestring | 0.3.3.1 | BSD3 | https://hackage.haskell.org/package/uri-bytestring-0.3.3.1 |
| uuid | 1.3.15 | BSD3 | https://hackage.haskell.org/package/uuid-1.3.15 |
| uuid-types | 1.0.5.1 | BSD3 | https://hackage.haskell.org/package/uuid-types-1.0.5.1 |
| vector | 0.13.1.0 | BSD3 | https://hackage.haskell.org/package/vector-0.13.1.0 |
| vector-algorithms | 0.9.0.1 | BSD3 | https://hackage.haskell.org/package/vector-algorithms-0.9.0.1 |
| vector-stream | 0.1.0.0 | BSD3 | https://hackage.haskell.org/package/vector-stream-0.1.0.0 |
| witherable | 0.4.2 | BSD-3-Clause | https://hackage.haskell.org/package/witherable-0.4.2 |
| yaml | 0.11.11.2 | BSD3 | https://hackage.haskell.org/package/yaml-0.11.11.2 |
| zip | 2.2.1 | BSD-3-Clause | https://github.com/simplex-chat/zip.git @ 2eff156c3aac |
| zlib | 0.6.3.0 | BSD3 | https://hackage.haskell.org/package/zlib-0.6.3.0 |
| zstd | 0.1.3.0 | BSD3 | https://hackage.haskell.org/package/zstd-0.1.3.0 |

---

## AGPL-3.0 Compliance

Under AGPL-3.0, you have the right to:
- Use the software for any purpose
- Study and modify the source code
- Distribute the software
- If you modify and provide network access, you must share source

The source of SimpleGo Messenger is this repository.

---

## Contact

Legal inquiries: https://github.com/IT-and-MORE-Systems/simplego-messenger/issues

SimpleX trademark: chat@simplex.chat

---

Last updated: November 26, 2026
