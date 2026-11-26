# Build system of the SimpleGo desktop app

How the Linux app (x86_64) is built from a fresh clone. The build is SimpleX Chat's: the same pinned build image
(`Dockerfile.build`, Ubuntu 22.04), the same library script (`scripts/desktop/build-lib-linux.sh`) and Gradle's
Compose Desktop packaging. Every native library is built from source; no prebuilt binary is downloaded.

## 1. What you need

- Linux x86_64 with Docker (or Windows with WSL2 and Docker), about 15 GB of free disk space.
- Network access for the first build: Ubuntu packages, GHC and cabal (pinned with their hashes in
  `Dockerfile.build`), the Hackage index and packages, the source repositories pinned in `cabal.project`, Gradle and
  its Maven dependencies.
- Time: about one to two hours for the first build (the Haskell core); later builds reuse the caches.

## 2. Steps

### 2.1 Clone

```sh
git clone https://github.com/IT-and-MORE-Systems/simplego-messenger.git
cd simplego-messenger
git submodule update --init --recursive
```

The submodule is `apps/multiplatform/external/nanohttpd/upstream` (NanoHTTPD, BSD-3-Clause).

### 2.2 The build image

The arguments are those of the Ubuntu 22.04 x86_64 entry of `.github/workflows/build.yml` (job `build-linux`).
The Dockerfile copies no files, so it is built without a context:

```sh
docker build -t build/22.04 \
  --build-arg TAG=22.04 \
  --build-arg HASH=sha256:5c8b2c0a6c745bc177669abfaa716b4bc57d58e2ea3882fb5da67f4d59e3dda5 \
  --build-arg GHC=9.6.3 \
  --build-arg USER_UID=$(id -u) --build-arg USER_GID=$(id -g) \
  - < Dockerfile.build
```

The image has GHC 9.6.3, cabal, JDK 17, cmake and the Android SDK; its user is `builder`, with your user and group
id, so the files it writes in the clone belong to you.

### 2.3 Start the container

```sh
docker run -it --rm -v "$PWD":/project -w /project build/22.04 bash
```

Add `-v simplego-cabal:/home/builder/.cabal` to keep the cabal store between containers.

### 2.4 The core library and its dependencies (in the container)

```sh
printf 'ignore-project: False\npackage direct-sqlcipher\n    flags: +openssl\n' > cabal.project.local
cabal update
DIST_DIR=dist-lib SKIP_VLC=1 scripts/desktop/build-lib-linux.sh
```

- `cabal.project.local` is what SimpleX Chat's job writes ("Prepare cabal.project.local"): SQLCipher with OpenSSL.
- `build-lib-linux.sh` builds `libsimplex.so` and copies it with the GHC libraries it needs into
  `apps/multiplatform/common/src/commonMain/cpp/desktop/libs/linux-x86_64/` (about 170 files).
- `SKIP_VLC=1` skips `prepare-vlc-linux.sh`, which would download a prebuilt VLC. SimpleGo uses the system's VLC
  instead (section 4).

### 2.5 OpenSSL

The core links against the image's `libcrypto.so.3` (Ubuntu 22.04's OpenSSL 3.0). Copy it next to the other
libraries, so the app does not depend on the OpenSSL of the computer it runs on:

```sh
cd apps/multiplatform
cp "$(ldd common/src/commonMain/cpp/desktop/libs/linux-x86_64/libHSdirect-sqlcipher-*.so | awk '/libcrypto/ {print $3}')" \
  common/src/commonMain/cpp/desktop/libs/linux-x86_64/
```

### 2.6 The app (in the container, in `apps/multiplatform`)

```sh
./gradlew --no-daemon createDistributable
```

- Gradle builds the JNI library `libapp-lib.so` with cmake (task `:desktop:cmakeBuildAndCopy`), compiles the Kotlin
  code and packages the app with a Java runtime (jpackage).
- The app is in `apps/multiplatform/release/main/app/simplego-messenger/`; start it with
  `bin/simplego-messenger`. Copy the folder to `/opt/simplego/messenger` to use the desktop file
  `desktop/src/jvmMain/resources/distribute/simplego-messenger.desktop`.

### 2.7 Tests

```sh
./gradlew --no-daemon :common:desktopTest :desktop:jvmTest
```

## 3. Build properties

| Property | Effect |
|:---------|:-------|
| `-Psimplego.buildCommit=<commit>` | the build commit shown in the version line; otherwise a `.build-commit` file at the root, otherwise `git rev-parse HEAD` |
| `-Psimplego.activation.trustTestKey=true` | the app trusts the TEST ONLY activation key (for tests with the files in `common/src/commonTest/resources/sxact`); every packaging task refuses it |

The version, `0.1.0-alpha`, is defined once in `desktop/build.gradle.kts` (`simpleGoVersion`); the Linux package
version is `0.1.0`.

## 4. Runtime requirements on the target computer

- Linux x86_64 with glibc 2.34 or newer (Debian 12 and 13, Ubuntu 22.04 and newer).
- Tor as a system service with its SOCKS port at `127.0.0.1:9050`, for the Tor network modes.
- VLC from the distribution (`vlc` packages) for audio and video; without it, everything else works.
- An activation file and its code.

## 5. Reproducibility

- The image is pinned by digest, the GHC and cabal downloads by their hashes, the Haskell source repositories by
  commit in `cabal.project`, the Gradle wrapper by version, the Kotlin and Compose versions in `gradle.properties`.
- `cabal.project` pins the Hackage index state (`index-state`), so the solver picks the same package versions on
  any day.
- The build commit is part of the app (the version line), so two builds of the same commit show the same version.

## 6. CI

No CI workflow runs the desktop app's tests yet. Run them, and the secret guard, locally with the commands of
[DEVELOPMENT.md](DEVELOPMENT.md), section 2; they need no secret and no native library.
