# Architecture of the SimpleGo desktop app

SimpleGo Messenger for Linux is SimpleX Chat's desktop app with SimpleGo's own interface and configuration on top.
This document names the parts, how data flows between them and where the trust boundaries are. Paths are relative
to `apps/multiplatform/` unless they start at the repository root.

## 1. Parts

| Part | Where | Origin |
|:-----|:------|:-------|
| Chat core (protocol, database, agent) | `src/` (Haskell), built into `libsimplex.so` | SimpleX Chat, unchanged |
| JNI bridge | `common/src/commonMain/cpp/desktop` | SimpleX Chat, unchanged |
| Shared Kotlin app | `common/src/commonMain` | SimpleX Chat, changed by SimpleGo (section 3) |
| Activation core | `common/src/commonMain/kotlin/chat/simplex/common/simplego/activation` | SimpleGo |
| Calculator code rules | `common/src/commonMain/kotlin/chat/simplex/common/simplego/unlock` | SimpleGo, the same rules as the phone app |
| Desktop platform | `common/src/desktopMain/kotlin/chat/simplex/common/{platform,views,...}` | SimpleX Chat, changed by SimpleGo |
| SimpleGo desktop interface | `common/src/desktopMain/kotlin/chat/simplex/common/simplego/desktop` | SimpleGo |
| Desktop entry and packaging | `desktop/` (`Main.kt`, `build.gradle.kts`) | SimpleX Chat, changed by SimpleGo |
| Phone app | `android/`, `calculator/`, `buildSrc/` | SimpleGo on SimpleX Chat's Android app |

The Kotlin app talks to the core only through SimpleX Chat's API (`model/SimpleXAPI.kt`, JSON commands over JNI).
SimpleGo adds no protocol and no server; it decides how the core is configured and what the user sees.

### 1.1 SimpleX Chat's core

The core holds the chat database (SQLite with SQLCipher), the message queues on SMP servers, files on XFTP
servers, and the end-to-end encryption (double ratchet with post-quantum key agreement for direct contacts). It is
built from source in SimpleX Chat's pinned build image, see [BUILD_SYSTEM.md](BUILD_SYSTEM.md).

### 1.2 The activation core

Shared with the phone app. It reads an activation file (`.sxact`), checks its structure and signature, derives the
key from the activation code, decrypts and checks the payload, and opens update files. Details:
[SECURITY_MODEL.md](SECURITY_MODEL.md), section 2.

### 1.3 The desktop app

| Component | Files (in `simplego/desktop`) | What it does |
|:----------|:------------------------------|:-------------|
| First start | `DesktopFirstStart.kt`, `ActivationFlow*.kt`, `ActivationCodeInput.kt`, `ProtectionPages.kt`, `ProtectionCodePages.kt` | the setup pages in place of SimpleX Chat's onboarding (section 2.1); no chat start before activation |
| Applier | `ActivationApplier.kt`, `DesktopConnection.kt` | applies servers and network mode to the core at every chat start, reads them back |
| Activation record | `DesktopActivationStore.kt`, `DesktopActivationKeys.kt` | the stored activation (`activation.json`, sealed under the data key), the trusted signing keys |
| Data key | `DataKey.kt`, `platform/Cryptor.desktop.kt` | the data key and its wraps (`data-key.json`); it seals the database passphrase in `settings.properties` and the activation record |
| Protection mode | `CalculatorDisguise.kt`, `CalculatorGate.kt`, `Calculator.kt`, `CalculatorViews.kt`, `CodeEntry.kt`, `CalculatorLauncher.kt`, `main/CalculatorCodeScene.kt` | optional, off by default: the app starts as a working calculator, and the calculator code opens the messenger and the data key |
| Support request | `SupportRequest.kt` | one contact request to the customer's support after activation |
| Connection page | `ConnectionPage*.kt` | network mode, servers (masked), Tor choice, in place of the network settings |
| Main window | `main/MainWindow*.kt`, `Sidebar.kt`, `GoDock.kt`, `GoMenu.kt`, `Boards.kt`, `Conversation*.kt` | the window, the sidebar, GO and its menu, the conversation |
| Security board | `main/DesktopSecurity.kt` | Tor SOCKS check, server test, network mode compared with the activation |
| Vault | `main/Vault*.kt` | notes, photos and files; the encrypted folder file |
| Settings | `main/Settings*.kt` | eight categories bound to SimpleX Chat's preferences and commands, among them Protection mode |
| Lock | `main/MainWindowLogic.kt`, `main/SettingsBackend.kt`, `CalculatorGate.kt` | with protection mode on: the calculator over the running messenger after inactivity, on lid close or session lock, or on a double click on GO |
| Developer tools | `DesktopDeveloperTools.kt` | the chat console: fixed off in a release build, a switch (off by default) only in a test build |
| Files | `OwnerOnlyFiles.kt` | owner-only permissions for everything the app creates |
| Version | `SimpleGoBuild.kt`, `desktop/build.gradle.kts` | "Version 0.1.0 alpha (build ...)" under the wordmark of the setup and the settings and as the title of Help and about; "SimpleGo · Version 0.1.0 alpha (build ...)" in the footer of the code pages |

## 2. Data flow

### 2.1 First start and activation

1. `Main.kt` sets `umask 077`, removes group and other permissions from the app's folders and configures the
   trusted activation keys from the build configuration.
2. `initApp()` (`platform/AppCommon.desktop.kt`) sets the developer tools (section 3) and reads the data key
   (`DesktopDisguise.prepare`). A new install gets a new data key in a plain wrap. Then it installs
   `DesktopFirstStart` and the main window.
3. Without an activation record, the setup pages run: the welcome, the activation file (the preinstalled
   `/etc/simplego/activation/messenger.sxact` or one the user picks), the code from the card ("Step n of 3" counts
   these three), the activated summary, and the name. No chat is started, so the core makes no network connection.
   Every page has the language switch (DE / EN) at the top right.
4. The activation core checks the file and decrypts it with the code. The record (`activation.json`) is sealed
   under the data key and written to the data folder.
5. The page "Protection mode" follows the name, with Off preselected. On opens the code pages: the code, typed as a
   calculation on the code's calculator, then once more to confirm (a short code asks first). The code wraps the
   data key and replaces its plain wrap. The profile is created after this choice, and the chat starts.
6. Right after the core starts, before anything else, the start hook (section 3) calls the applier: SimpleX Chat's
   preset operators off, exactly the file's servers, the network mode. Everything is read back; a difference stops
   the chat.
7. The last page "All set" lists the own servers, Tor or direct connections, the support contact and, only when it
   was turned on, protection mode. "Open SimpleGo" opens the chats.
8. The support request is sent in the background.

### 2.2 Every later start

- With protection mode off (the data key in a plain wrap): steps 1 and 2, then the chat starts with step 6, and step
  8 until the request was sent once.
- With protection mode on (the data key under the code): steps 1 and 2 show only the calculator. Nothing of the
  messenger runs before the code was typed once: no chat core, no network connection, no notification. The code,
  typed as a calculation and ended with "=", unwraps the data key; then the messenger starts with steps 6 and 8.

The applier runs at every chat start, so a setting changed outside SimpleGo's screens is reset to the activation.

### 2.3 Messages and the vault

The conversation and the vault use SimpleX Chat's API (`apiLoadMessages`, `apiSendMessages`,
`apiCreateChatItems`). Vault items are the profile's private notes in the chat database; their files are in the
app's files folder, encrypted by the core. Only the vault's folder tree is a file of SimpleGo's own
(`vault-folders.json`).

### 2.4 Settings

`main/SettingsBackend.kt` reads and writes SimpleX Chat's preferences (`appPrefs`) and calls its API, for example
`apiSetNetworkConfig`, the chat item time to live, the import of a database archive. SimpleGo's own settings
(protection mode, the lock, notifications) use their own preference keys. Turning protection mode on or off and
changing the code open the same code pages as the setup, beside the settings list; turning it off and changing the
code ask for the current code first.

## 3. Hooks into SimpleX Chat's code

SimpleGo keeps SimpleX Chat's files as they are where possible and adds hooks:

| Hook | File | Used for |
|:-----|:-----|:---------|
| The chat start hook | `common/src/commonMain/.../model/`, called in `startChat` | applying the activation before anything else |
| `SimpleGoFirstStart` | `common/src/commonMain/.../views/onboarding/SimpleGoFirstStart.kt` | the activation in place of the onboarding |
| `SimpleGoMainWindow` | `common/src/commonMain/.../views/chatlist/SimpleGoMainWindow.kt` | the desktop main window in place of SimpleX Chat's |
| `SimpleGoNetworkLock` | `common/src/commonMain/.../usersettings/networkAndServers/SimpleGoNetworkLock.kt` | the connection page in place of the network and server settings |
| The desktop's cryptor | `common/src/desktopMain/.../platform/Cryptor.desktop.kt` | the passphrases SimpleX Chat keeps in the settings file, sealed under the data key |

Removed on the desktop: audio and video calls (WebRTC, outside Tor), the update checker (it fetched SimpleX Chat's
releases from GitHub outside Tor), linking a mobile device, and the database passphrase row of Backup and data. The
developer tools are fixed off in a release build ("Set by your administrator"); only a test build offers the switch,
off by default.

## 4. Folders

| Folder | Content |
|:-------|:--------|
| `$XDG_CONFIG_HOME/simplego-messenger` (default `~/.config/simplego-messenger`) | `settings.properties` (SimpleX Chat's preferences, among them the database passphrase, sealed under the data key; SimpleGo's own settings) |
| `$XDG_DATA_HOME/simplego-messenger` (default `~/.local/share/simplego-messenger`) | the chat database, the files, `data-key.json`, `activation.json`, `vault-folders.json` |
| `$XDG_DATA_HOME/applications/simplego-messenger.desktop` and `$XDG_DATA_HOME/icons/hicolor/192x192/apps/simplego-messenger-calculator.png` | only while protection mode is on: the menu entry "Calculator" with the calculator's icon; removed when it is turned off |
| `/etc/simplego/activation/messenger.sxact` | an optional preinstalled activation file |

SimpleGo never uses SimpleX Chat's folders, so both apps can be installed on one computer.

## 5. Trust boundaries

| Boundary | Who is on the other side | What SimpleGo relies on |
|:---------|:-------------------------|:------------------------|
| Activation file | whoever handed over the file | the Ed25519 signature of a trusted release key; the code typed by the user |
| SMP and XFTP servers | the customer's server operator | SimpleX Chat's end-to-end encryption; servers learn no identities |
| Network | the local network, the internet provider | Tor (SOCKS proxy of the system's Tor, onion hosts) as the activation sets it; TLS |
| Contacts | other SimpleGo or SimpleX Chat users | SimpleX Chat's protocol; groups cannot be created or joined |
| Local user account | the user, or someone with the user's files or the unlocked session | with protection mode on, the calculator code: without it the data key does not unwrap, nor what it seals (the database passphrase, the activation record); with it off, nothing beyond owner-only files; a running, unlocked session is not protected, see [SECURITY_MODEL.md](SECURITY_MODEL.md) |
| Other local users | other accounts on the same computer | owner-only file permissions |
| Build | whoever builds the app | release builds trust only release keys and keep the developer tools off; the TEST ONLY key only in test builds |

[SECURITY_MODEL.md](SECURITY_MODEL.md) describes each of them, with what is protected and what is not.
