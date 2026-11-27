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
| First start | `DesktopFirstStart.kt`, `ActivationFlow*.kt`, `ActivationCodeInput.kt` | the activation screens in place of SimpleX Chat's onboarding; no chat start before activation |
| Applier | `ActivationApplier.kt`, `DesktopConnection.kt` | applies servers and network mode to the core at every chat start, reads them back |
| Activation record | `DesktopActivationStore.kt`, `DesktopActivationKeys.kt` | the stored activation (`activation.json`), the trusted signing keys |
| Support request | `SupportRequest.kt` | one contact request to the customer's support after activation |
| Connection page | `ConnectionPage*.kt` | network mode, servers (masked), Tor choice, in place of the network settings |
| Main window | `main/MainWindow*.kt`, `Sidebar.kt`, `GoDock.kt`, `GoMenu.kt`, `Boards.kt`, `Conversation*.kt` | the window, the sidebar, GO and its menu, the conversation |
| Security board | `main/DesktopSecurity.kt` | Tor SOCKS check, server test, network mode compared with the activation |
| Vault | `main/Vault*.kt` | notes, photos and files; the encrypted folder file |
| Settings | `main/Settings*.kt` | seven categories bound to SimpleX Chat's preferences and commands |
| Lock | `main/CalculatorScreen.kt`, `main/MainWindowLogic.kt`, `main/SettingsBackend.kt` | the cover after inactivity, on lid close or session lock |
| Files | `OwnerOnlyFiles.kt` | owner-only permissions for everything the app creates |
| Version | `SimpleGoBuild.kt`, `desktop/build.gradle.kts` | "Version 0.1.0 alpha (build ...)" under the wordmark, "SimpleGo Messenger 0.1.0 alpha (build ...)" where no wordmark stands above it |

## 2. Data flow

### 2.1 First start and activation

1. `Main.kt` sets `umask 077`, removes group and other permissions from the app's folders and configures the
   trusted activation keys from the build configuration.
2. `initApp()` (`platform/AppCommon.desktop.kt`) installs `DesktopFirstStart` and the main window.
3. Without an activation record, the activation screens run. The file is the preinstalled
   `/etc/simplego/activation/messenger.sxact` or one the user picks; the user types the code. No chat is started, so
   the core makes no network connection.
4. The activation core checks the file and decrypts it with the code. The record (`activation.json`) is written to
   the data folder.
5. The chat starts. Right after the core starts, before anything else, the start hook (`model/SentinelChatStart.kt`)
   calls the applier: SimpleX Chat's preset operators off, exactly the file's servers, the network mode. Everything
   is read back; a difference stops the chat.
6. The support request is sent in the background.

### 2.2 Every later start

Steps 1, 2, 5 and 6 (6 only until the request was sent once). The applier runs again at every chat start, so a
setting changed outside SimpleGo's screens is reset to the activation.

### 2.3 Messages and the vault

The conversation and the vault use SimpleX Chat's API (`apiLoadMessages`, `apiSendMessages`,
`apiCreateChatItems`). Vault items are the profile's private notes in the chat database; their files are in the
app's files folder, encrypted by the core. Only the vault's folder tree is a file of SimpleGo's own
(`vault-folders.json`).

### 2.4 Settings

`main/SettingsBackend.kt` reads and writes SimpleX Chat's preferences (`appPrefs`) and calls its API, for example
`apiSetNetworkConfig`, the chat item time to live, export and import of the database. SimpleGo's own settings (the
lock, notifications) use their own preference keys.

## 3. Hooks into SimpleX Chat's code

SimpleGo keeps SimpleX Chat's files as they are where possible and adds hooks:

| Hook | File | Used for |
|:-----|:-----|:---------|
| `SentinelChatStart` | `common/src/commonMain/.../model/SentinelChatStart.kt`, called in `startChat` | applying the activation before anything else |
| `SimpleGoFirstStart` | `common/src/commonMain/.../views/onboarding/SimpleGoFirstStart.kt` | the activation in place of the onboarding |
| `SimpleGoMainWindow` | `common/src/commonMain/.../views/chatlist/SimpleGoMainWindow.kt` | the desktop main window in place of SimpleX Chat's |
| `SimpleGoNetworkLock` | `common/src/commonMain/.../usersettings/networkAndServers/SimpleGoNetworkLock.kt` | the connection page in place of the network and server settings |

Removed on the desktop: audio and video calls (WebRTC, outside Tor), the update checker (it fetched SimpleX Chat's
releases from GitHub outside Tor), linking a mobile device. The developer tools are off unless the user switches them
on in the settings.

## 4. Folders

| Folder | Content |
|:-------|:--------|
| `$XDG_CONFIG_HOME/simplego-messenger` (default `~/.config/simplego-messenger`) | `settings.properties` (SimpleX Chat's preferences, among them the database key) |
| `$XDG_DATA_HOME/simplego-messenger` (default `~/.local/share/simplego-messenger`) | the chat database, the files, `activation.json`, `vault-folders.json` |
| `/etc/simplego/activation/messenger.sxact` | an optional preinstalled activation file |

SimpleGo never uses SimpleX Chat's folders, so both apps can be installed on one computer.

## 5. Trust boundaries

| Boundary | Who is on the other side | What SimpleGo relies on |
|:---------|:-------------------------|:------------------------|
| Activation file | whoever handed over the file | the Ed25519 signature of a trusted release key; the code typed by the user |
| SMP and XFTP servers | the customer's server operator | SimpleX Chat's end-to-end encryption; servers learn no identities |
| Network | the local network, the internet provider | Tor (SOCKS proxy of the system's Tor, onion hosts) as the activation sets it; TLS |
| Contacts | other SimpleGo or SimpleX Chat users | SimpleX Chat's protocol; groups cannot be created or joined |
| Local user account | the user, or someone with the unlocked session | nothing: the session's owner can read the app's files, see [SECURITY_MODEL.md](SECURITY_MODEL.md) |
| Other local users | other accounts on the same computer | owner-only file permissions |
| Build | whoever builds the app | release builds trust only release keys; the TEST ONLY key only in test builds |

[SECURITY_MODEL.md](SECURITY_MODEL.md) describes each of them, with what is protected and what is not.
