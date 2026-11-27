# Security model of the SimpleGo desktop app

What SimpleGo Messenger 0.1.0 alpha for Linux protects, how, and what it does not protect. SimpleX Chat's own
security (end-to-end encryption, queues without identifiers, servers) applies unchanged; see SimpleX Chat's
[security documents](../SECURITY.md) and [protocol](../protocol). This document covers what SimpleGo adds or
configures. Paths are relative to `apps/multiplatform/common/src/`.

## 1. Threat model

| Who | Can | SimpleGo's answer |
|:----|:----|:------------------|
| Someone who hands the user a forged activation file | point the app at their own servers | only files signed with a trusted release key are accepted (section 2) |
| Someone who copies an activation file | activate another laptop with it | the file is useless without its code, which is not stored |
| The network (Wi-Fi, provider) | see which servers the laptop talks to | Tor with onion hosts, as the activation sets it (section 3) |
| A server operator | see queues and timing, not content or identities | SimpleX Chat's protocol, unchanged |
| Another local user account | read the app's files | owner-only permissions on everything the app creates (section 7) |
| Someone who reads the user's files while the app is closed, or a copy of them | open the database and the activation record | with protection mode on, only with the calculator code (sections 4 and 5); with it off (the default), **not protected** beyond owner-only files |
| Someone with the unlocked session while the messenger runs | read everything the app can read | **not protected**: the data key stays in memory after the first unlock; the lock only covers the window (section 6) |
| A thief of a powered-off laptop | read the disk | protection mode as above; the operating system's full-disk encryption for everything else |
| A malicious build | trust a test key, open the chat console | release packaging refuses the test key (section 2.4), and a release build keeps the developer tools off (section 6.4) |

## 2. Activation file

### 2.1 Format (SXACT version 1)

Code: `commonMain/kotlin/chat/simplex/common/simplego/activation`.

- A 66-byte header, all integers big-endian: the magic `SXACT`, the version 1, the KDF algorithm and its
  parameters (memory in KiB, iterations, lanes, a 16-byte salt), the AEAD algorithm and its 12-byte nonce, the
  signature algorithm, the 16-byte id of the signing key and the length of the ciphertext.
- The ciphertext with its 16-byte tag, then a 64-byte signature. The whole file is at most 64 KiB and exactly
  66 + ciphertext + 64 bytes long.
- Key derivation: Argon2id (version 0x13) from the activation code; memory 64 to 256 MiB, 3 to 10 iterations, 1 to 4
  lanes; any other value is refused before any work is done.
- Encryption: AES-256-GCM with a 128-bit tag; the whole header is the associated data.
- Signature: Ed25519 over `"SXACT-v1-SIG\0"`, the header and the ciphertext. The key id is the first 16 bytes of
  the SHA-256 of the public key.

### 2.2 Order of checks

1. size, magic, version;
2. the KDF and its bounds, the AEAD and signature algorithms;
3. the exact length;
4. the key id is in the trusted list;
5. the signature verifies.

Only then is the code used: the key is derived, the content decrypted and the payload checked strictly (its
version, kind, ids, the device class `desktop`, the network mode and the host rules of that mode; onion names must
be valid v3 names with their SHA3-256 checksum). A wrong code shows a hint and waits two seconds.

### 2.3 The activation code

Two six-digit numbers (100000 to 999999) joined by one of `+ - x :`, typed as on a calculator. The input is mapped
to one canonical form (`×` and `*` to `x`, `÷` and `/` to `:`, the minus sign to `-`, spaces and a trailing `=`
dropped), and that string is the Argon2id password. It is not evaluated, never stored, and wiped after use.

### 2.4 Trusted keys and test builds

- `desktopMain/.../simplego/desktop/DesktopActivationKeys.kt` holds the trusted release keys. **In 0.1.0 alpha the
  list is empty**: no release signing key exists yet, so a release build activates no file until it gets one.
- The TEST ONLY key (public key `7e63...51d4`, key id `dbbf...911e`) is trusted only by a build made with
  `-Psimplego.activation.trustTestKey=true`. Such a build says "Test build: trusts the test activation key" in its
  settings, and `desktop/build.gradle.kts` refuses every packaging task in it (only `createDistributable` runs, for
  tests).
- The public half of the TEST ONLY key is in the repository where tests need it:
  `DesktopActivationKeys.kt` (the test build's trusted key), `commonTest/.../activation/SxactTestSupport.kt`,
  `commonTest/resources/sxact/keys/sxact-TEST-ONLY-signing-key.pub`, `commonTest/resources/sxact/README.md` and
  `vectors.json`. Its private half is not in the repository. Knowing a public key lets nobody sign a file.
- The test vectors in `commonTest/resources/sxact` are signed with the TEST ONLY key and contain synthetic
  addresses only (onion names starting with `testonly`, hosts under `example.invalid`).

### 2.5 Updates

An update file is encrypted with the update key that the activation stored (its id is in the salt field, and the
KDF parameters are zero). It must name the same customer and device class and have a higher sequence than the last
one applied, so an old update cannot be replayed. An update may rotate the update key. The desktop keeps only the
current update key. **In 0.1.0 alpha the desktop has no screen to import an update file**; the core and the record
support it.

### 2.6 The activation record

`activation.json` in the data folder holds the customer reference, the device class, the network mode, the servers
and the support address, the update key, the last sequence and the dates. It is sealed under the data key (section
4) and written to an owner-only temporary file, synced and renamed. It is as well protected as the data key: with
protection mode on, nobody can read the customer's server addresses from it without the calculator code; with it
off, anyone who can read the user's files can.

## 3. Network and Tor

| Mode (from the activation) | What the app sets |
|:---------------------------|:------------------|
| `tor_required` | SOCKS proxy of the system's Tor (`127.0.0.1:9050`), onion hosts required; every server must have an onion host |
| `tor_optional` | the same, or direct if the user chooses it on the connection page; every server needs an onion and a clearnet host |
| `direct` | no proxy, clearnet hosts |

- SimpleGo does not ship Tor; the system's Tor service must run. Without it, nothing connects in the Tor modes.
- SOCKS authentication isolates the circuits (SimpleX Chat's `ISOLATE` mode).
- Private message routing keeps SimpleX Chat's defaults (always, fallback only to protected servers).
- At every chat start, SimpleX Chat's preset operators and their servers are turned off, exactly the activation's
  servers are set and the network mode applied; the result is read back and any difference stops the chat.
- The network mode, onion hosts, private routing and operators are shown locked in the settings. The Tor proxy's
  host and port, the circuits per profile and the timeouts can be changed.
- Before activation the chat never starts, so the app makes no network connection. With protection mode on, the
  same holds at every start until the calculator code was typed.
- Removed because they leave Tor: audio and video calls (WebRTC over UDP, exposes the IP address) and the update
  checker (GitHub). Link previews are off by default.

## 4. The data key

Code: `desktopMain/.../simplego/desktop/DataKey.kt`, `desktopMain/.../platform/Cryptor.desktop.kt`.

- The data key is 32 random bytes from `SecureRandom`, created at the first start. It lives only in memory once it
  was unwrapped, is never logged, and is copied for each use and wiped afterwards.
- It seals, with AES-256-GCM, a random 96-bit nonce per write and the value's purpose as associated data (a value
  sealed for one purpose does not open for another):
  - the database key, which SimpleX Chat keeps in `settings.properties` (section 5);
  - the activation record `activation.json` (section 2.6);
  - the date and the digits of the calculator code shown in the settings.
- Before the data key is unwrapped nothing can be opened, and a write fails instead of storing a plain value.
- `data-key.json` in the data folder holds the data key as a list of wraps, owner-only from the start (a 0600
  temporary file, forced to disk, then an atomic rename). Every change writes the whole new file first, and the last
  wrap is never removed, so a crash at any moment leaves a file that opens.

| Wrap | When | Protection |
|:-----|:-----|:-----------|
| `code` | protection mode on | Argon2id (version 0x13) over the normalized calculator code with the phone app's parameters (64 MiB, 3 iterations, parallelism 1, 32 bytes), then AES-256-GCM of the data key; parameters outside the limits (8 KiB to 256 MiB, 1 to 16 iterations, parallelism 1 to 4) are refused before any derivation |
| `plain` | protection mode off (the default) | the data key itself: the protection of an owner-only file |

Consequence: **with protection mode on, a forgotten calculator code means the data on that laptop cannot be opened
any more.** There is no recovery in 0.1.0 alpha. With protection mode off, someone who can read the user's home
folder can open the database and the activation record; use the operating system's full-disk encryption.

## 5. Database key

- At the first start, the core's database (SQLCipher) gets a random passphrase from 32 bytes of `SecureRandom`,
  as in SimpleX Chat.
- SimpleX Chat keeps it in `settings.properties` in the configuration folder; on the desktop SimpleGo's cryptor
  stores it sealed under the data key (section 4), so the file holds only ciphertext.
- SimpleX Chat's screen for an own database passphrase (also one entered at every start) is not offered: its row is
  removed from Backup and data. The calculator code protects the database key instead.
- Local files (attachments, vault photos and files) are always encrypted by the core (`forceEncryptedFiles`).

## 6. Protection mode

Optional and off by default. It is chosen on the setup's page "Protection mode" after the name, or later in
Settings > Protection mode.

### 6.1 The calculator code

- A calculation of two numbers with 2 to 6 digits each, the first digit 1 to 9, joined by `+`, `-`, `×` or `÷`.
  The rules are shared with the phone app (`commonMain/.../simplego/unlock/CalculatorCode.kt`), so both apps accept
  the same codes: any Unicode decimal digit, the usual operator variants, spaces, digit grouping and a trailing `=`
  are normalized; a decimal number never matches.
- While a new code is typed, its strength shows (by the shorter number: 6 digits strong, 4 or 5 medium, 2 or 3
  weak); a weak code asks before it is set. The code is typed twice; the second time shows nothing of what is typed.
- Turning protection mode off and changing the code ask for the current code first. A new code re-wraps the data
  key in one atomic write.

### 6.2 The start

- With a code wrap, the app starts as a calculator that really calculates: window, taskbar, tray and menu say
  "Calculator" with the phone calculator's icon. The messenger's screens are not composed, the chat core is not
  started, the app makes no network connection and shows no notification.
- "=" shows the result of every calculation at once. An input that is a valid code is then checked in the
  background; the right code unwraps the data key, its line leaves the history and the messenger opens. A wrong code
  is a calculation like any other: no hint, its line stays in the history.
- The calculator's history and memory live only in memory for the run.
- While protection mode is on, the app writes a menu entry "Calculator" with the calculator's icon into the user's
  applications folder; turning it off removes the entry (only one the app wrote itself).

### 6.3 The lock

- With protection mode on, the calculator covers the window after the chosen time of inactivity (5, 15 or 60
  minutes, or never, the default), when the lid closes or the session locks (where logind's signals can be followed
  with `gdbus monitor`), and on a double click on GO. With it off, nothing locks, and the settings say "Only with
  protection mode on."
- The lock only covers the window: the core keeps running, messages keep arriving, no notification shows, and the
  data key stays in memory. The code opens the window again. It hides the messenger from someone looking at the
  screen and from someone at the keyboard who does not know the code; it does not protect the running session from
  someone who can read the app's memory or act as the user.

### 6.4 The developer tools

The developer tools (the chat console) can send any command to the core, including network commands that the
settings show locked. A release build keeps them fixed off ("Set by your administrator") at every start. Only a
test build offers the switch, off by default.

## 7. Files on the computer

- `Main.kt` sets `umask 077` through JNA before any file is written, which covers the core too, and removes group and
  other permissions from the configuration, data and temporary folders (`OwnerOnlyFiles.kt`, symbolic links are
  not followed).
- SimpleGo uses its own folders (`simplego-messenger`) and never reads SimpleX Chat's.

## 8. The vault

- Notes, photos and files are the profile's private notes in the chat database; their files are encrypted by the
  core. They never leave the laptop.
- The folder tree is `vault-folders.json` in the data folder (`desktopMain/.../simplego/desktop/main/VaultFolderStore.kt`):
  - content: AES-256-GCM under a random 32-byte data key of its own, a fresh 12-byte nonce at every write, associated
    data `simplego-vault-folders/<version>/data`;
  - that key is wrapped with AES-256-GCM under a key derived with HKDF-SHA256 from the database key and a random
    32-byte salt, so the folder file follows the data key of section 4 through the database key;
  - the file has a list of wraps;
  - when the database key changes, only the wrap is renewed; a file that cannot be opened is never
    overwritten;
  - writes go to an owner-only temporary file that is renamed.
- Format version 2 gives every folder one kind (photos, notes or files); version 1 is migrated on the next write.

## 9. Backup

- The export of a backup is not available in 0.1.0 alpha (the row is disabled).
- The import of a database archive is SimpleX Chat's. An import, or deleting the database, also deletes
  `vault-folders.json`.

## 10. What is not in the repository

No release signing key, no real activation file or code, no server or onion address of a customer, no TEST ONLY
private key. The secret guard (`scripts/simplego`) refuses a commit that adds them.
