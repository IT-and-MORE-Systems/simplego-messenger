# Architecture

*Part of the [SimpleGo security suite](../README.md#the-simplego-security-suite): SimpleGo Messenger, Desktop, OS, Phone, hardware client, Provisioning and Distribution.*

SimpleGo Messenger is SimpleX Chat 7.1.10 with its core unchanged and the Kotlin apps changed. This document describes the parts, how data flows between them, and where the trust boundaries are.

---

## Place in the SimpleGo suite

SimpleGo Messenger is one part of the SimpleGo security suite; the parts belong together (see also [the suite in the README](../README.md#the-simplego-security-suite)):

| Part | Link | What it does |
|:-----|:-----|:-------------|
| SimpleGo Messenger | [simplego-messenger](https://github.com/IT-and-MORE-Systems/simplego-messenger) (this repository) | The messenger on the phone, today on a Pixel with GrapheneOS; the iPhone app is in preparation |
| SimpleGo Desktop | [simplego-messenger/apps/multiplatform/desktop](https://github.com/IT-and-MORE-Systems/simplego-messenger/tree/main/apps/multiplatform/desktop) | The same messenger on the laptop; runs inside SimpleGo OS |
| SimpleGo OS | [simplego-os](https://github.com/IT-and-MORE-Systems/simplego-os) | The hardened laptop system; off means encrypted |
| SimpleGo Phone | [simplego-phone](https://github.com/IT-and-MORE-Systems/simplego-phone) | Our own phone with an ESP32-P4 and a touchscreen; in development |
| SimpleGo hardware client | [SimpleGo](https://github.com/IT-and-MORE-Systems/SimpleGo) | The ESP32 client: dedicated secure communication devices |
| SimpleGo Provisioning | [simplego-provisioning](https://github.com/IT-and-MORE-Systems/simplego-provisioning) | The admin tool: checks, prepares, activates and delivers every device of a customer, sets its options, prepares its groups and directory |
| SimpleGo Distribution | [simplego-distribution](https://github.com/IT-and-MORE-Systems/simplego-distribution) | Install images and packages, built from source |

---

## Parts

| Part | Where | What it is |
|:-----|:------|:-----------|
| Core | `src/`, `simplex-chat.cabal`, `cabal.project`, `flake.nix` | The SimpleX Chat core in Haskell (chat protocol, the SimpleX agent of `simplexmq`, the encrypted database). Built as the native library `libsimplex` and called from Kotlin through JNI. Unchanged from SimpleX Chat 7.1.10, whose core has the version 7.1.7.0. |
| Shared app code | `apps/multiplatform/common/src/commonMain` | The app in Kotlin and Compose Multiplatform: the model and the core API (`model/SimpleXAPI.kt`, `model/ChatModel.kt`), the views, the theme. |
| Android specific code | `apps/multiplatform/common/src/androidMain` | Platform code of the shared module for Android. |
| Desktop specific code | `apps/multiplatform/common/src/desktopMain`, `apps/multiplatform/desktop` | Platform code and the entry point of the desktop app. |
| Android app | `apps/multiplatform/android` | The Android application: activities, services, the calculator's launcher entry, and the SimpleGo modules listed below. |
| Calculator | `apps/multiplatform/calculator` | The GrapheneOS fork of the AOSP calculator as an Android library module, with a formula hook for the app. |
| Build logic | `apps/multiplatform/buildSrc` | Plain Java: generates the built-in servers from files outside the repository and checks the test switches. |
| Terminal client | `apps/simplex-chat` | Upstream's command line client, part of the core package. |
| Bot API docs | `bots/`, `packages/` | Upstream's API documentation and type generator, and the client packages. |

### SimpleGo modules of the Android app

All under `apps/multiplatform/android/src/main/java/chat/simplex/app/`:

| Module | Content |
|:-------|:--------|
| `unlock/` | The unlock code (Argon2id record, Keystore cipher, store), the lock and unlock flow, the activation code and its content provider, the code change, screen capture and recents rules. |
| `setup/` | The setup assistant: language (English first, German one tap away), theme, notifications, profile name, personal code (typed in the calculator in setup mode). |
| `security/` | The device check: key attestation, certificate chain, GrapheneOS verified boot keys. |
| `notifications/` | The calculator-only notification. |
| `servers/` | The built-in servers, the network mode, the test switch for a failed server check. |
| `support/` | The contact request to the built-in support address. |
| `vault/` | The Vault of the open profile root: its encrypted store, the filing of received files, the metadata reader, and its removal (`VaultRemoval.kt`). |

In the shared code, the SimpleGo parts are mostly in files named `SimpleGo*`: the chat list, dock and menu (`views/chatlist/`), the conversation (`views/chat/SimpleGoConversation.kt`, `SimpleGoReactionEffects.kt`), the settings (`views/usersettings/SimpleGoSettings*.kt`), the security centre (`model/SimpleGoSecurity.kt`, `views/chatlist/SimpleGoSecurityBoard.kt`), the theme (`ui/theme/`), and the server check after a chat start (`model/SimpleGoChatStart.kt`, `model/SimpleGoServerCheck.kt`).

### The way through the app

Below `apps/multiplatform/common/src/commonMain/kotlin/chat/simplex/common/simplego/`:

| Part | Code | What it is |
|:-----|:-----|:-----------|
| App registry | `apps/SgApps.kt` | The one place that says which Apps this build has and in which state each of them is: absent, installed (switched off), active, required. The section row, the Apps page, the quick functions of the Dock, the group functions (`views/remote/GroupsSwitch.kt`) and the settings read it from here. The states and the order of the Apps are part of the sealed record of the open profile root (`unlock/AppSettings.kt`), are read before the core starts on that root, and stay while the core runs, in Standby too. Removing the Groups leaves and deletes every group of that root while the core runs on it (`unlock/GroupsRemoval.kt`, `unlock/GroupsLeaving.kt`); it goes on after a lock, a restart or a time without a network, and until it is done the App is hidden and cannot be switched on. Channels and Spaces are known and not carried: they have no tile, no view and no entry. |
| Home model | `home/SgHome.kt` | Where the messenger is (`SgPlace`): a main view (Messages, Groups) and the page above it, if one is open (Vault, Apps). It gives the tiles of the row, says which view a chat belongs to, and is put back to the start by GO and by every lock. |
| Favourites | `favourites/SgFavourites.kt` | The favourites bar at the left of the list (`views/chatlist/SimpleGoFavouritesBar.kt`), on Android. An entry is a target (`FavTarget`): a kind and an id, for the Chats, the Apps page, an App, a contact, a group, an area of the Vault or a settings page (by a fixed id; kind 7 of the stored form). Name, picture, unread number and whether it is shown at all are looked up when the bar is drawn: a conversation in the core's list by its id, an App in the registry, an area in the Vault's list of areas. A tap does what the same tap in the list, on the Apps page or on the Vault's home does. A deleted conversation takes its entry along; an App that is off hides its entry and those of what it holds, a removed App takes them for good. A bar belongs to a chat profile (a user of the core): the bar of the current one is shown, with its own entries and its own switch, and its part goes only when that chat profile is deleted. The stored form (`FavouritesCode`) holds the parts of all chat profiles in a fixed size, room for eight with hundreds of entries each, and keeps entries of a kind this build does not know. The Android app keeps it in a sealed file per profile root (`unlock/FavouritesSettings.kt`), reads it at the unlock before the list is drawn, and drops it from memory at every lock. The conversations marked as favourites in SimpleX are taken over once per chat profile; their mark in the database stays as it is. |
| Settings | `views/usersettings/SimpleGoSettings.kt`, `SimpleGoSettingsMenu.kt`, `SimpleGoTextSizePage.kt`, `SimpleGoSettingsPages.kt`, `simplego/settings/` | The menu of the Phone on Android: the profile, the Apps and the groups Connection, Privacy and Device, every row with its state and a page behind it; a row exists only where its function does. Every setting stores through `SgSettingSave`: what cannot be stored goes back and the bar over the Dock says "Setting not saved". The automatic lock is a value of the open root's sealed record (`SgAutoLock`, in the app `unlock/AutoLock.kt`), taken over once from GO's double tap at the first unlock. Relays shows the rows and the count of the server test of the security centre (`model/SimpleGoSecurity.kt`), kept in memory only, with the hosts shortened. The text size is applied to the running activity without making it anew. A page with a back chevron has a star; its id, a fixed text, is what the favourites bar stores. |
| Size table | `text/SgTextSizes.kt`, `text/SgText.kt` | The four steps of the text size with every size of a list row, the header, the tiles and the cells. A chosen step is in the sealed record; until there is one the step follows the font size of Android (up to 1.0 Normal, below 1.3 Large, from 1.3 Extra large). The Android activity of the messenger carries the step as the font scale of its configuration, so every other text, the native message field and separate windows follow too; the calculator and the setup assistant keep Android's. A name that is too long steps down to three quarters of its size before it ends with three dots. |
| Contact fold | `fold/SgFold.kt` | Every row of a main view with at least one line has an arrow at its right; it folds the conversation open (`views/chatlist/SimpleGoFold.kt` and the list in `SimpleGoChatList.kt`). The lines and their conditions come from `sgFoldLines`, which holds what the menus of the row offered before, and the questions are asked in the line (`SgAsk`); deleting runs the functions of the contact and group pages. The movement is one: the rows move and fade and the lines are uncovered while drawing, the list is not composed again with every frame and does not scroll, and the order of the list stays while a conversation is open. It closes by its arrow, the X in GO's place, Back, a tap on the free area, an entry of the favourites bar, the section row, another main view, opening a conversation or any page, and at once when the conversation is gone, the chat profile changes or the messenger locks. The pages "info" and "security code" are loaded without opening the conversation (`views/chatlist/SimpleGoFoldPages.kt`); while one is up its conversation stands for the open one on the group's pages, and a page that is itself a conversation (reports, a support chat) opens it, to close it again with the pages. |
| Movement | `motion/SgSlide.kt`, `motion/SgBarSwap.kt`, `motion/SgLift.kt`, `views/chatlist/SimpleGoMotion.kt` | Every time, curve and spring of what slides on Android is in one object, `SgSlide`. The rule: nothing that slides crosses the favourites bar or lies over other content; the line at the bar's right edge is where content disappears and comes out, and without the bar the screen's left edge is. A change of the main view takes the old content into the bar and then brings the new one out, at the top of its list, never both at once (`SgBarSwap`). A tap during the movement is taken: while the old content goes in, the newest choice comes out afterwards; while the new one comes out, it turns round from where it is and the next one follows. Before a Vault or Apps page comes down from under the section row, the bar goes into the left edge; back, the page leaves first (`sgPagePlan`). The content, GO's menu and the security centre or settings are one strip with one edge between them (`SgLift`). A tap during these movements turns them round where they are. A conversation comes from the right while list and bar give way and darken. What moves is moved while drawing or laying out, what comes is composed before it moves, and content on its way takes no touch and is not read out. The state of every movement lives in the composition, so a lock leaves nothing behind. With Android's animations off only the change happens. |
| Menu | `ui/SgMenu.kt` | The one menu: it rises out of the top line of the Dock, and GO becomes the X in its ring that closes it. A screen describes a menu (`SgMenu`, `SgMenuEntry`) and shows it with `SgMenus.show`; the main screen draws it. The warning over the whole screen (`SgWarning`) is next to it. |
| Dock | `dock/` | The quick functions as data: the assignment of the sides and of the double tap (`SgDockFunctions.kt`), and what a tap does (`SgDock.kt`). A function whose App is off is a free place; a double tap that pointed to one locks instead (`host/lock`). |

The Android namespace stays `chat.simplex.app` and the Kotlin packages stay `chat.simplex.*`, so that SimpleX Chat releases can be merged. Every release brings new German texts that say "Sie", while SimpleGo's German texts address the user with "du": rewrite them as part of the merge (`GermanTextsTest` in the desktop tests names each one that is left, and checks the placeholders against the English texts). The application id is set at build time (`simplego.applicationId`, default `dev.simplego.messenger`).

---

## Data flow

### Opening the messenger (Android)

1. The launcher entry and "open calculator" of the system start `com.android.calculator2.Calculator`, the root of the app's task. It is a working calculator.
2. On "=" the calculator passes the formula to the app through the formula hook. If it has the shape of a code, the app checks it against the stored Argon2id record off the UI thread.
3. With the right code the app starts `MainActivity` (the messenger, not exported) on top of the calculator in the same task. Anything else stays a calculation.
4. When the app goes to the background or the screen turns off, every messenger activity is finished; the calculator is the next view.

### First start of a delivered phone

1. At delivery the activation code is stored from the adb shell through the content provider `<application id>.activation`, which answers only the shell and root.
2. Typing the activation code in the calculator starts the setup assistant (`SetupActivity`).
3. The assistant starts in English, with German one tap away, and asks for the language, theme, notifications and profile name; the personal code is typed in the calculator in setup mode and handed to the assistant in memory.
4. After the confirmation the unlock record is stored, the profile is created, the built-in servers are applied, the support contact request is sent, and the messenger opens.

### Messages

1. The app calls the core through `ChatController` (`model/SimpleXAPI.kt`); the core encrypts end to end and talks to the relays.
2. Every connection of the core goes through the SOCKS proxy at `localhost:9050`, which is a Tor client on the phone, with `.onion` hosts required.
3. On every start of the chat, before anything else uses a connection, the app applies the built-in servers if the profile does not use exactly them, and checks them. If that fails, the chat stops again and the app says so.
4. Events from the core come back to `ChatController`, which updates the model; notifications are built by `NtfManager` and show only the calculator's name.

### Build time

`buildSrc` reads the folder named by `simplego.secretsDir` in `local.properties` and writes the servers and the support address into a generated Kotlin source in the build directory. Nothing of it is in the repository.

---

## Trust boundaries

| Boundary | What crosses it | How it is controlled |
|:---------|:----------------|:---------------------|
| Calculator to messenger | The formula on "=" | Only a code that matches the Argon2id record opens the messenger; the messenger activity is not exported, so other apps cannot start it. |
| adb shell to app | The activation code | The activation provider answers only the shell and root; every other caller gets a `SecurityException`. |
| App to Android Keystore | The unlock and activation records | AES-256-GCM with non-exportable keys, in StrongBox where the phone has it, otherwise in the TEE. |
| App to core | Commands and events (JNI) | The core runs in the app process; its database is encrypted with SQLCipher. |
| Phone to network | All traffic of the core | Only through the Tor SOCKS proxy on the phone; `.onion` hosts required; the network mode "Tor only" is stored and locked. |
| Phone to relays | Encrypted messages and files | End-to-end encryption; the relays never see content and have no user identifiers. |
| App to the system | Notifications, recents, screenshots | Notifications show only the calculator's name; the calculator and the setup are secure windows; the messenger leaves no screenshot in the recent apps screen. |
| Build to source | Server addresses | Supplied from outside the repository at build time, never committed. |
