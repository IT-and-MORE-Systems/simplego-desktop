# Developing the SimpleGo desktop app

## 1. Setup

| Tool | Version | Note |
|:-----|:--------|:-----|
| JDK | 17 | Gradle 8.12 does not run on newer JDKs; set `JAVA_HOME` to a JDK 17 |
| Gradle | 8.12 | the wrapper in `apps/multiplatform` (`gradlew`, `gradlew.bat`) |
| Python | 3.8 or newer | the secret guard |
| Docker | any recent | only for the Linux build of the native libraries ([BUILD_SYSTEM.md](BUILD_SYSTEM.md)) |

```sh
git clone https://github.com/IT-and-MORE-Systems/simplego-messenger.git
cd simplego-messenger
git submodule update --init --recursive
sh scripts/simplego/install-secret-guard.sh
```

The Kotlin code compiles and its tests run on Linux and Windows without the native libraries. To start the
app you need the libraries of the Linux build in `apps/multiplatform/common/src/commonMain/cpp/desktop/libs/`
(never committed).

For the Android module, Gradle needs an Android SDK named in `apps/multiplatform/local.properties` (`sdk.dir=...`).
That file is git-ignored and must never be committed; it may also name the secret files of the phone app's build.

## 2. Compile and test

From `apps/multiplatform`:

```sh
./gradlew :common:compileKotlinDesktop
./gradlew :desktop:compileKotlinJvm -x :desktop:cmakeBuildAndCopy
./gradlew :common:desktopTest :desktop:jvmTest -x :desktop:cmakeBuildAndCopy
```

`-x :desktop:cmakeBuildAndCopy` skips the JNI library, which needs the native libraries. Only SimpleGo's tests:

```sh
./gradlew :common:desktopTest --tests "chat.simplex.common.simplego.*"
```

| Tests | Where | What |
|:------|:------|:-----|
| Activation core | `common/src/commonTest/.../simplego/activation` | every test vector, the code input, payload and host rules |
| Calculator code | `common/src/commonTest/.../simplego/unlock` | the code rules shared with the phone app, the strength |
| Desktop | `common/src/desktopTest/.../simplego/desktop` | activation flow, applier, store, data key, protection mode and the calculator, owner-only files, main window, GO menu, vault, settings, version |
| Desktop entry | `desktop/src/jvmTest` | the generated build configuration |

## 3. Code layout

- SimpleGo's desktop code: `common/src/desktopMain/kotlin/chat/simplex/common/simplego/desktop` (activation, first
  start, connection page, data key, protection mode) and its `main/` (main window, vault, settings).
- Shared with the phone app: `common/src/commonMain` (`simplego/activation`, `simplego/unlock`, `simplego/ui`, `ui/theme`, the hooks of
  [ARCHITECTURE.md](ARCHITECTURE.md), section 3). A change there affects the phone app too.
- SimpleGo's texts of the desktop: `common/src/desktopMain/moko-resources/base/strings.xml` (English) and
  `de/strings.xml` (German); every text in both files.
- Packaging and version: `desktop/build.gradle.kts`.

## 4. Testing with activation files

The files in `common/src/commonTest/resources/sxact` are signed with the TEST ONLY key, which only a test build
trusts. After the native libraries are built ([BUILD_SYSTEM.md](BUILD_SYSTEM.md)):

```sh
./gradlew createDistributable -Psimplego.activation.trustTestKey=true
```

Such a build shows "Test build: trusts the test activation key" in its settings and cannot be packaged. The codes of
the vectors are in `vectors.json`. Their servers are synthetic, so an activated test app connects to nothing. An
end-to-end test needs an activation file for your own test servers, signed with a key the build trusts; such a file
never goes into the repository (the guard and `.gitignore` refuse `*.sxact` outside the vectors).

## 5. Rules

- Commits: Conventional Commits, split by module ([CONTRIBUTING.md](../../CONTRIBUTING.md)).
- No secrets, real addresses or machine names in code, tests or messages; the guard checks every commit.
  `python3 scripts/simplego/secret-guard.py --all --since v7.1.4` checks every file SimpleGo changed.
- SimpleX Chat's files stay as they are wherever a hook can do the job.
- No setting in the interface without a working backend.
