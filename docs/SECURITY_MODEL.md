# Security Model

*Part of the [SimpleGo security suite](../README.md#the-simplego-security-suite): SimpleGo Messenger, Desktop, OS, Phone, hardware client, Provisioning and Distribution.*

What SimpleGo Messenger encrypts and how, which keys exist, what it protects against, and what it does not. It describes the code of version 0.1.0-alpha; it is not an audit.

---

## What is encrypted, and how

| Data | Protection | Code |
|:-----|:-----------|:-----|
| Messages | End-to-end encrypted by the SimpleX core with the SimpleX double ratchet; direct chats also use a post-quantum key exchange in the ratchet. The relays only see encrypted data. | core (`src/`, `simplexmq`), unchanged from SimpleX Chat 7.1.10 (core version 7.1.7.0) |
| Files | Encrypted on the phone before upload to the XFTP relays; the key travels inside the end-to-end encrypted message. | core |
| Connections | TLS to the relays, over Tor through the SOCKS proxy on the phone; `.onion` hosts required. | core; defaults and lock in `NetCfg` and `servers/NetworkMode.kt` |
| Local database | Encrypted with SQLCipher by the core. By default the app creates a random passphrase and stores it encrypted with a key of the Android Keystore (SimpleX Chat's behaviour, unchanged). | core, `Cryptor.android.kt` |
| Unlock code | Never stored. The app stores an Argon2id hash of it (64 MiB memory, 3 iterations, parallelism 1, 16 byte random salt, 32 byte hash), and encrypts that record with AES-256-GCM under a non-exportable key of the Android Keystore, in StrongBox where the phone has it, otherwise in the TEE. | `unlock/UnlockCodeHasher.kt`, `unlock/KeystoreRecordCipher.kt`, `unlock/UnlockCodeStore.kt` |
| Activation code | Stored the same way as the unlock code, in its own file with its own key. | `unlock/Activation.kt` |
| Vault | A key derived from the database key of the profile seals the index of the Vault with AES-256-GCM; every file has a key of its own, which is only in that index. Received files keep the core's local encryption, with their key moved into the index. | `vault/VaultCrypto.kt`, `vault/VaultStore.kt` |
| Favourites bar | One file per profile, also for a profile that is not used: AES-256-GCM under a key derived from the database key of that profile, or random bytes. It holds kinds and ids, never a name or a picture. From outside it shows only its size, which is always the same, however many entries or chat profiles there are. | `unlock/ProfileRoots.kt`, `unlock/FavouritesSettings.kt` |
| Server list | Built into the APK at build time from files outside the repository. The app stores only a hash of the list it applied. | `buildSrc`, `servers/BuiltInServers.kt` |

---

## Keys

| Key | Where it lives | Leaves the phone |
|:----|:---------------|:-----------------|
| Ratchet and queue keys of each chat | Core database (SQLCipher) | No |
| Database passphrase | Encrypted with an Android Keystore key, by default | No |
| Unlock code record key | Android Keystore (StrongBox or TEE), non-exportable | No |
| Activation record key | Android Keystore (StrongBox or TEE), non-exportable | No |
| Attestation key of the device check | Android Keystore, created for each check | Only its public certificate chain is read by the app itself |

---

## Threat model

### What it is built to protect against

| Threat | What the app does |
|:-------|:------------------|
| Someone picks up or looks at the phone | The launcher, the recent apps screen and the notifications show a calculator. The messenger opens only with the unlock code and closes when it leaves the screen or the screen turns off. |
| Someone who sees the settings on an unlocked phone | Settings > Relays shows of an onion host only the first and the last four characters of the name, never a fingerprint, a password or a port, also not to a screen reader. |
| The network watches the phone | All traffic goes through Tor. The network sees Tor traffic, not which relays the phone uses. |
| A relay operator | Relays carry end-to-end encrypted data in one-way queues and have no user identifiers. With Tor they do not see the IP address of the phone. |
| Servers outside the group | The app uses only the built-in relays; every preset operator is off and the list is checked on every start of the chat. If the check fails, the chat stops. |
| A copied unlock record | The record is encrypted with a key that never leaves the phone's Keystore, so the Argon2id hash cannot be attacked on another computer. |
| Other apps on the phone | The messenger activity is not exported, the activation provider answers only the adb shell and root, and notifications carry no content. |
| Calls that leak the IP address | Calls are removed; WebRTC does not go through Tor. |

### What it does not protect against

- **A phone taken while the messenger is open.** Whoever holds an unlocked phone with the messenger on screen can read it until it locks.
- **Someone who sees or guesses the code.** The calculator never counts wrong entries: there is no counter, no delay and no wipe. Each check costs one Argon2id computation on the phone, but a short code (the minimum is two numbers of two digits) can be found by trying. Use long numbers.
- **A close look at the phone.** The calculator is for a quick look. The system settings show the app with its application id, permissions, storage and data use; the APK contains the messenger; a Tor app runs on the phone. Forensic tools and analysis of the installed app find the messenger.
- **A compromised phone.** Malware with root rights, a compromised operating system or hardware attacks on the Keystore are out of scope. The device check of the security centre shows whether the phone runs a verified GrapheneOS with a locked bootloader; it cannot detect every compromise, and it does not check Google's revocation list, because the app connects to nothing but its own relays.
- **Screenshots inside the messenger.** The calculator and the setup assistant are secure windows. Inside the messenger, screenshots follow SimpleX Chat's privacy setting "Protect app screen", which is on by default and then blocks screenshots and screen recording there too. If it is off, the messenger can be captured.
- **Metadata on the relays.** Relays see when encrypted messages arrive in which queue, and their sizes in fixed blocks. They do not see who the queue belongs to.
- **Contacts.** A contact can copy, photograph or forward what they receive.

---

## What is removed with an App

An App is switched off or removed per profile; the other profile is not touched and nothing about it is shown.

| Action | What is deleted | What stays |
|:-------|:----------------|:-----------|
| Deactivate Groups or the Vault | Nothing | Everything. Received files are still filed in a Vault that is switched off. |
| Remove Groups | Every group of the profile with all its messages. The phone first leaves the group, so that its members hear of it, and then deletes it. Without a network this waits until the phone is connected again, also after a lock or a restart; until then the App is hidden and cannot be switched on. | The private conversations, the Vault, the groups of the other profile. The members of a group keep their own copies. |
| Remove the Vault | The index of the Vault first, with the key of every file, then every file, folder and view, and the old private notes with their attachments, which the Vault shows. Afterwards the folder has the shape of a Vault that was never used. | The attachments in the conversations, the settings of the profile, the Vault of the other profile. |

The removal of the Vault is written into the sealed record of the profile together with the state "removed", and the order to delete stays there until everything is gone. If the app is ended in between, the rest is deleted at the next unlock, before a Vault can open, and the App cannot be switched on earlier. A removed Vault files nothing; switched on again it starts empty.

An App that is removed also takes its entries out of the favourites bar of the profile for good: its own, and those of the groups or of the areas of the Vault. Deactivated, it only hides them.

**What this does not do.** The files are deleted, not overwritten: flash memory gives an app no way to overwrite a place. Until the storage uses the place again, a forensic tool may find encrypted remains. A file that was copied out of a conversation still opens with the key in the database of the profile, as long as that conversation keeps it. The private notes are deleted by the core in its database, as SimpleX Chat clears a conversation.

---

## The calculator that opens the messenger

**What it does**

- The launcher icon and name are those of a calculator; "open calculator" from the system opens it. It calculates like any calculator.
- The messenger opens only when the unlock code is typed and "=" is pressed. It is started on top of the calculator and is finished again when the app goes to the background, the screen turns off, or the messenger is left with Back.
- What the automatic lock does, when the app goes to the background, the screen turns off or "Lock now" is tapped, is chosen per profile in Settings > Lock, in the sealed record of the profile, apart from what GO's double tap runs: **Standby** (the keys stay in memory and SimpleGo keeps receiving) or **Deactivated** (the network is off and the keys are wiped from memory until the next unlock). With hard mode every lock is Deactivated. A value that cannot be read counts as Standby: a lock never waits for it and never fails because of it.
- The calculator window is secure for its whole life: no screenshot and nothing in the recent apps screen. The messenger leaves no screenshot in the recent apps screen.
- Every notification shows only the calculator's name and icon, in the language of the phone, also on the lock screen. The app asks for the notification permission only in the setup assistant, or when the user taps "Allow notifications" in the notification settings.

**What it does not do**

- It does not hide that the app exists or that it is more than a calculator from anyone who inspects the phone or the APK.
- It does not encrypt anything by itself; the protection of the data comes from the encryption above.
- It does not lock the phone. The Android screen lock is separate and should be set.

---

## Reporting

Security issues: see [SECURITY.md](../SECURITY.md).
