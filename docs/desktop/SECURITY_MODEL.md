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
| Another local user account | read the app's files | owner-only permissions on everything the app creates (section 6) |
| Someone with the unlocked session or the user's account | read everything the app can read | **not protected** in this version (sections 4 and 7) |
| A thief of a powered-off laptop | read the disk | protected only by full-disk encryption of the operating system; see section 4 |
| A malicious build | trust a test key | release packaging refuses the test key (section 2.4) |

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
and the support address, the update key, the last sequence and the dates. It is written to an owner-only temporary
file, synced and renamed. **It is not encrypted**: it has the protection of the database key (section 4), owner-only
permissions. Anyone who can read the user's files can read the customer's server addresses.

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
- Before activation the chat never starts, so the app makes no network connection.
- Removed because they leave Tor: audio and video calls (WebRTC over UDP, exposes the IP address) and the update
  checker (GitHub). Link previews are off by default.

## 4. Database key

SimpleGo keeps SimpleX Chat's mechanism unchanged:

- At the first start, the core's database (SQLCipher) gets a random passphrase from 32 bytes of `SecureRandom`.
- On Linux, SimpleX Chat keeps it in `settings.properties` in the configuration folder. SimpleX Chat's desktop has
  no key store: the value is stored **unencrypted** (base64), protected only by the file's owner-only permissions.
- The user can set an own passphrase in Backup and data, and choose to enter it at every start. Then it is not on
  the disk. In 0.1.0 alpha that choice locks the vault's folders after the next start (section 5).
- Local files (attachments, vault photos and files) are always encrypted by the core (`forceEncryptedFiles`).

Consequence: with the default setting, someone who can read the user's home folder can open the database. Use the
operating system's full-disk encryption, or a passphrase entered at every start.

## 5. The vault

- Notes, photos and files are the profile's private notes in the chat database; their files are encrypted by the
  core. They never leave the laptop.
- The folder tree is `vault-folders.json` in the data folder (`desktopMain/.../simplego/desktop/main/VaultFolderStore.kt`):
  - content: AES-256-GCM under a random 32-byte data key, a fresh 12-byte nonce at every write, associated data
    `simplego-vault-folders/<version>/data`;
  - the data key is wrapped with AES-256-GCM under a key derived with HKDF-SHA256 from the database key and a random
    32-byte salt;
  - the file has a list of wraps, so a second wrap (planned: under the calculator code) can be added;
  - when the database key changes, only the wrap is renewed; a file that cannot be opened is never overwritten;
  - writes go to an owner-only temporary file that is renamed.
- Format version 2 gives every folder one kind (photos, notes or files); version 1 is migrated on the next write.
- Known limit: with a database passphrase entered at every start, the app never gets that passphrase, so after the
  next start the folders cannot be opened ("Folders are not available"); the items themselves stay.

## 6. Files on the computer

- `Main.kt` sets `umask 077` through JNA before any file is written, which covers the core too, and removes group and
  other permissions from the configuration, data and temporary folders (`OwnerOnlyFiles.kt`, symbolic links are
  not followed).
- SimpleGo uses its own folders (`simplego-messenger`) and never reads SimpleX Chat's.

## 7. The lock

- After the chosen time of inactivity (5, 15 or 60 minutes, or never, the default), when the lid closes or the
  session locks (logind's signals through `gdbus monitor`), or on a double click on GO, a calculator covers the
  window.
- **In 0.1.0 alpha the calculator is a cover without a code**: any click returns to the messenger. It hides the
  window from someone looking at the screen; it protects nothing from someone at the keyboard. The calculator with
  its own code, and with it the second wrap of the vault's key, follows in a later version.
- The developer tools (the chat console) can send any command to the core, including network commands that the
  settings show locked. They are off unless the user switches them on.

## 8. Backup

Export and import of the database are SimpleX Chat's. The export needs an own database passphrase (SimpleX Chat
refuses to export while the random first passphrase is in use), and the archive is protected by that passphrase.
An import, or deleting the database, also deletes `vault-folders.json`. A SimpleGo backup of its own is planned.

## 9. What is not in the repository

No release signing key, no real activation file or code, no server or onion address of a customer, no TEST ONLY
private key. The secret guard (`scripts/simplego`) refuses a commit that adds them.
