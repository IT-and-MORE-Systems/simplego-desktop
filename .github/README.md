# SimpleGo Messenger for the Linux desktop

SimpleGo is a private messenger by IT & MORE Systems. This repository holds the source code of
its desktop app for Linux (x86_64): SimpleGo Messenger 0.1.0 alpha.

SimpleGo is based on [SimpleX Chat](https://github.com/simplex-chat/simplex-chat), the messenger
without user identifiers. The repository starts from SimpleX Chat's tag `v7.1.4`; SimpleGo's
changes are on top of it. SimpleX Chat's own README is unchanged in [README.md](../README.md).

## Licence

SimpleGo, like SimpleX Chat, is licensed under the GNU Affero General Public License version 3
(AGPL-3.0), see [LICENSE](../LICENSE). [NOTICE](../NOTICE) names the copyright holders.

The name SimpleGo and its logo (the mark and the wordmark) are not part of the licence grant.
A modified version must not be published under the SimpleGo name or with its logo. SimpleX Chat's
names, logo and graphic assets are not covered by the licence either; see SimpleX Chat's
[TRADEMARK](../docs/TRADEMARK.md) and [ASSETS_LICENSE](../assets/ASSETS_LICENSE.md).

## What is different from SimpleX Chat

- The desktop app has SimpleGo's own interface: the activation at the first start, the main
  window, the vault (encrypted notes, photos and files on the laptop), the settings and the lock
  after inactivity.
- The app is activated with an activation file (`.sxact`) and its code, issued by IT & MORE
  Systems. The file brings the servers, the network mode and the support contact. Neither real
  activation files nor their keys are part of this repository; the test files in
  `apps/multiplatform/common/src/commonTest/resources/sxact` use synthetic addresses and a key that
  only test builds trust.
- Some upstream functions are not offered on the desktop (for example the update checker, the
  developer tools and the link to a mobile device).

## Building the desktop app from source

The Linux app is built in SimpleX Chat's pinned build image (`Dockerfile.build`), as SimpleX
Chat's own release job does. The native libraries are built from source; no prebuilt binaries are
downloaded. You need Docker on a Linux x86_64 machine (or WSL2).

1. Clone the repository and initialise the submodule:

   ```sh
   git clone <this repository> simplego-desktop
   cd simplego-desktop
   git submodule update --init --recursive
   ```

2. Build the image (the arguments of the Ubuntu 22.04 entry of `.github/workflows/build.yml`):

   ```sh
   docker build -f Dockerfile.build -t build/22.04 \
     --build-arg TAG=22.04 \
     --build-arg HASH=sha256:5c8b2c0a6c745bc177669abfaa716b4bc57d58e2ea3882fb5da67f4d59e3dda5 \
     --build-arg GHC=9.6.3 \
     --build-arg USER_UID=$(id -u) --build-arg USER_GID=$(id -g) \
     .
   ```

3. Start a container with the repository at `/project`:

   ```sh
   docker run -it --rm -v "$PWD":/project -w /project build/22.04 bash
   ```

4. Inside the container, build the core library (Haskell) and the JNI libraries:

   ```sh
   printf 'ignore-project: False\npackage direct-sqlcipher\n    flags: +openssl\n' > cabal.project.local
   cabal update
   SKIP_VLC=1 scripts/desktop/build-lib-linux.sh
   ```

5. Copy the OpenSSL library the core links against next to the others, then build the app:

   ```sh
   cd apps/multiplatform
   cp "$(ldd common/src/commonMain/cpp/desktop/libs/linux-x86_64/libHSdirect-sqlcipher-*.so | awk '/libcrypto/ {print $3}')" \
     common/src/commonMain/cpp/desktop/libs/linux-x86_64/
   ./gradlew createDistributable
   ```

   The app is in `apps/multiplatform/release/main/app/simplego-messenger`; start it with
   `bin/simplego-messenger`. Video and audio playback use the system's VLC (`vlc` packages of the
   distribution).

The tests of the desktop code run with `./gradlew :common:desktopTest :desktop:jvmTest` from
`apps/multiplatform`. A build with `-Psimplego.activation.trustTestKey=true` trusts the test key of
the test files; the release packaging tasks refuse that property.

## Contributing: the secret guard

The repository has a pre-commit check that refuses a commit adding keys, activation files or
codes, passwords, tokens, onion and IP addresses, mail addresses, phone numbers or names of our
machines. Install it once per clone:

```sh
sh scripts/simplego/install-secret-guard.sh
```

[scripts/simplego/README.md](../scripts/simplego/README.md) describes what it checks and how a
value that is meant to be public is allowed.
