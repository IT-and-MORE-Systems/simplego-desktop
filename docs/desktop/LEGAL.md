# Legal overview and third-party components of the desktop app

SimpleGo Messenger is licensed under the GNU Affero General Public License version 3 ([LICENSE](../../LICENSE)).
This file lists the legal documents and every third-party component of the Linux desktop app with its licence and
source, and states whether it may be combined with AGPL-3.0. The phone app's components (the Android module, the
calculator module) are listed by the phone app's documentation; the calculator's are in
`apps/multiplatform/android/THIRD_PARTY_NOTICES.md`.

## 1. Legal documents

| Document | What it says |
|:---------|:-------------|
| [LICENSE](../../LICENSE) | the AGPL-3.0, SimpleX Chat's licence text, unchanged |
| [NOTICE](../../NOTICE) | the copyright holders: IT & MORE Systems, SimpleX Chat Ltd and the SimpleX Chat contributors |
| [DISCLAIMER.md](DISCLAIMER.md) | no warranty, limitation of liability, intended use, security notice (English and German) |
| [TRADEMARK.md](TRADEMARK.md) | third-party trademarks and our use of them; SimpleGo's name and logo (English and German) |
| [docs/TRADEMARK.md](../TRADEMARK.md) | SimpleX Chat's trademark policy |
| [assets/ASSETS_LICENSE.md](../../assets/ASSETS_LICENSE.md) | SimpleX Chat's graphic assets |
| [desktop/THIRD_PARTY_NOTICES.md](../../apps/multiplatform/desktop/THIRD_PARTY_NOTICES.md) | the fonts of the desktop app |
| [docs/dependencies](../dependencies/README.md) | SimpleX Chat's list of native and Haskell dependencies, with their licence texts |

**Source code.** The app's Help and about page links to this repository ("Source code"), which holds the
corresponding source of every build, as section 13 of the AGPL-3.0 requires for a modified version used over a
network.

## 2. Compatibility with AGPL-3.0

Every component below is under a licence that may be combined with AGPL-3.0: permissive licences (Apache-2.0, MIT,
BSD, ISC, Zlib, the Unicode licence, the Bouncy Castle licence, the SIL Open Font License for fonts), the LGPL-2.1
or later, GPL-3.0 or later (section 13 of GPL-3.0 and AGPL-3.0 allows the combination), and the GPL-2.0 with the
Classpath Exception for the Java runtime. **No component with an incompatible licence was found** (for example
GPL-2.0-only, EPL without a secondary licence, CDDL, or a non-commercial licence).

Apache-2.0 is compatible with GPL-3.0 and AGPL-3.0, but not with GPL-2.0-only: none of the code is GPL-2.0-only.

## 3. Native and core components

| Component | Licence | Source | Note |
|:----------|:--------|:-------|:-----|
| SimpleX Chat (core and apps) | AGPL-3.0 | https://github.com/simplex-chat/simplex-chat | this repository's base, tag `v7.1.4` |
| simplexmq (SimpleX Messaging Protocol) | AGPL-3.0 | https://github.com/simplex-chat/simplexmq | pinned in `cabal.project` |
| direct-sqlcipher, sqlcipher-simple | BSD-3-Clause | https://github.com/simplex-chat/direct-sqlcipher, https://github.com/simplex-chat/sqlcipher-simple | SimpleX Chat's forks, pinned in `cabal.project` |
| SQLCipher | BSD-3-Clause style | https://github.com/sqlcipher/sqlcipher | inside direct-sqlcipher |
| Haskell libraries of the core | BSD-3-Clause, BSD-2-Clause, MIT, ISC and combinations with IJG, Zlib, libpng-2.0, Unlicense | Hackage and the repositories pinned in `cabal.project` | SimpleX Chat's list: [docs/dependencies/HASKELL.md](../dependencies/HASKELL.md) |
| GHC runtime and base libraries | BSD-3-Clause | https://gitlab.haskell.org/ghc/ghc | shipped as shared libraries next to `libsimplex.so` |
| libffi | MIT | https://github.com/libffi/libffi | shipped |
| GMP (`libgmp`) | LGPL-3.0-or-later or GPL-2.0-or-later | https://gmplib.org | dynamically linked from the system |
| OpenSSL 3.0 (`libcrypto.so.3`) | Apache-2.0 | https://github.com/openssl/openssl | Ubuntu 22.04's, shipped next to the core (see [BUILD_SYSTEM.md](BUILD_SYSTEM.md)) |
| mozjpeg, libspng, miniz, stb_image_resize, Compact ICC Profiles | IJG and BSD-3-Clause, BSD-2-Clause and libpng-2.0, MIT, MIT or public domain, CC0-1.0 | see [docs/dependencies/README.md](../dependencies/README.md) | image resizing in the core |
| VLC (`libvlc`) | LGPL-2.1-or-later | https://code.videolan.org/videolan/vlc | the system's VLC, not shipped |
| Java runtime (OpenJDK 17, bundled by jpackage) | GPL-2.0 with the Classpath Exception | https://openjdk.org | Amazon Corretto 17 of the build image |
| NanoHTTPD | BSD-3-Clause | https://github.com/NanoHttpd/nanohttpd | submodule `apps/multiplatform/external/nanohttpd/upstream` |
| Inter 3.019 | OFL-1.1 | https://github.com/rsms/inter | font, licence in the app's `licenses/` |
| Space Grotesk 2.000 | OFL-1.1 | https://github.com/floriankarsten/space-grotesk | font, licence in the app's `licenses/` |
| Calculator launcher icon (`ic_launcher_calculator.png`, 192 x 192) | Apache-2.0 | https://android.googlesource.com/platform/packages/apps/ExactCalculator (Android Open Source Project) | the phone calculator module's icon (`apps/multiplatform/calculator/src/main/res/mipmap-xxxhdpi`), copied unchanged to `common/src/desktopMain/resources/simplego/calculator.png`: the window, tray and menu icon while the calculator disguise is on |

## 4. Java and Kotlin libraries

Generated from the Gradle dependency tree of the desktop app (`./gradlew :desktop:dependencies --configuration
jvmRuntimeClasspath`, which includes the `common` module): 176 modules in 52 groups. "Determined from" says where the
licence was read: the module's POM, the licence files or manifest in its jar, or the project's published licence
where the jar carries none.

The tree was resolved on Windows, so the platform artifacts of Compose and Skiko appear with `windows-x64`; the
Linux build uses the same modules with `linux-x64`, under the same licence.

| Group | Artifacts and versions | Licence | Determined from | Source |
|:------|:-----------------------|:--------|:----------------|:-------|
| `androidx.annotation` | `annotation:1.9.1`, `annotation-jvm:1.9.1` | Apache-2.0 | project licence | https://android.googlesource.com/platform/frameworks/support |
| `androidx.arch.core` | `core-common:2.2.0` | Apache-2.0 | project licence | https://android.googlesource.com/platform/frameworks/support |
| `androidx.collection` | `collection:1.5.0`, `collection-jvm:1.5.0` | Apache-2.0 | project licence | https://android.googlesource.com/platform/frameworks/support |
| `androidx.lifecycle` | `lifecycle-common:2.8.5`, `lifecycle-common-jvm:2.8.5`, `lifecycle-runtime:2.8.5`, `lifecycle-runtime-desktop:2.8.5`, `lifecycle-viewmodel:2.8.5`, `lifecycle-viewmodel-desktop:2.8.5` | Apache-2.0 | project licence | https://android.googlesource.com/platform/frameworks/support |
| `com.charleskorn.kaml` | `kaml:0.59.0`, `kaml-jvm:0.59.0` | Apache-2.0 | project licence | https://github.com/charleskorn/kaml |
| `com.github.Dansoftowner` | `jSystemThemeDetector:3.8` | Apache-2.0 | project licence | https://github.com/Dansoftowner/jSystemThemeDetector |
| `com.github.ajalt.colormath` | `colormath:3.2.0`, `colormath-jvm:3.2.0` | MIT | project licence | https://github.com/ajalt/colormath |
| `com.github.oshi` | `oshi-core:6.4.13` | MIT | POM | https://github.com/oshi/oshi |
| `com.godaddy.android.colorpicker` | `compose-color-picker-jvm:0.7.0` | MIT | project licence | https://github.com/godaddy/compose-color-picker |
| `com.google.protobuf` | `protobuf-java:3.23.2` | BSD-3-Clause | jar metadata | https://github.com/protocolbuffers/protobuf |
| `com.ibm.icu` | `icu4j:73.1` | Unicode licence of ICU (MIT-style) | jar metadata | https://github.com/unicode-org/icu |
| `com.mikepenz` | `multiplatform-markdown-renderer:0.34.0`, `multiplatform-markdown-renderer-jvm:0.34.0`, `multiplatform-markdown-renderer-m2:0.34.0`, `multiplatform-markdown-renderer-m2-jvm:0.34.0` | Apache-2.0 | POM | https://github.com/mikepenz/multiplatform-markdown-renderer |
| `com.russhwolf` | `multiplatform-settings:1.1.1`, `multiplatform-settings-jvm:1.1.1` | Apache-2.0 | project licence | https://github.com/russhwolf/multiplatform-settings |
| `com.squareup.okio` | `okio:3.9.0`, `okio-jvm:3.9.0` | Apache-2.0 | project licence | https://github.com/square/okio |
| `com.sshtools` | `two-slices:0.9.1` | Apache-2.0 | jar metadata | https://github.com/sshtools/two-slices |
| `commons-io` | `commons-io:2.13.0` | Apache-2.0 | jar metadata | https://github.com/apache/commons-io |
| `commons-logging` | `commons-logging:1.0.4` | Apache-2.0 | project licence | https://github.com/apache/commons-logging |
| `de.jangassen` | `jfa:1.2.0` | Apache-2.0 | jar metadata | https://github.com/0x4a616e/jfa |
| `dev.icerock.moko` | `graphics:0.10.2`, `graphics-jvm:0.10.2`, `resources:0.27.1`, `resources-compose:0.27.1`, `resources-compose-jvm:0.27.1`, `resources-jvm:0.27.1` | Apache-2.0 | POM | https://github.com/icerockdev/moko-resources |
| `io.github.g00fy2` | `versioncompare:1.4.1` | Apache-2.0 | project licence | https://github.com/G00fY2/version-compare |
| `it.krzeminski` | `snakeyaml-engine-kmp:2.7.5`, `snakeyaml-engine-kmp-jvm:2.7.5` | Apache-2.0 | project licence | https://github.com/krzema12/snakeyaml-engine-kmp |
| `net.java.dev.jna` | `jna:5.14.0`, `jna-jpms:5.14.0`, `jna-platform:5.14.0`, `jna-platform-jpms:5.14.0` | Apache-2.0 OR LGPL-2.1-or-later | project licence | https://github.com/java-native-access/jna |
| `net.lingala.zip4j` | `zip4j:2.11.5` | Apache-2.0 | jar metadata | https://github.com/srikanth-lingala/zip4j |
| `net.sf.trove4j` | `trove4j:3.0.3` | LGPL-2.1-or-later | project licence | https://bitbucket.org/trove4j/trove |
| `net.thauvin.erik.urlencoder` | `urlencoder-lib:1.5.0`, `urlencoder-lib-jvm:1.5.0` | BSD-3-Clause | project licence | https://github.com/ethauvin/urlencoder |
| `org.apache.commons` | `commons-compress:1.21` | Apache-2.0 | jar metadata | https://github.com/apache/commons-compress |
| `org.apache.xmlgraphics` | `batik-anim:1.17`, `batik-awt-util:1.17`, `batik-bridge:1.17`, `batik-codec:1.17`, `batik-constants:1.17`, `batik-css:1.17`, `batik-dom:1.17`, `batik-ext:1.17`, `batik-gvt:1.17`, `batik-i18n:1.17`, `batik-parser:1.17`, `batik-rasterizer:1.17`, `batik-script:1.17`, `batik-shared-resources:1.17`, `batik-svg-dom:1.17`, `batik-svggen:1.17`, `batik-svgrasterizer:1.17`, `batik-transcoder:1.17`, `batik-util:1.17`, `batik-xml:1.17`, `xmlgraphics-commons:2.9` | Apache-2.0 | POM | https://github.com/apache/xmlgraphics-batik |
| `org.boofcv` | `boofcv-core:1.1.3`, `boofcv-feature:1.1.3`, `boofcv-geo:1.1.3`, `boofcv-io:1.1.3`, `boofcv-ip:1.1.3`, `boofcv-ip-multiview:1.1.3`, `boofcv-learning:1.1.3`, `boofcv-recognition:1.1.3`, `boofcv-reconstruction:1.1.3`, `boofcv-sfm:1.1.3`, `boofcv-types:1.1.3` | Apache-2.0 | project licence | https://github.com/lessthanoptimal/BoofCV |
| `org.bouncycastle` | `bcprov-jdk18on:1.86` | MIT (Bouncy Castle Licence) | POM | https://github.com/bcgit/bc-java |
| `org.ddogleg` | `ddogleg:0.23.2` | Apache-2.0 | project licence | https://github.com/lessthanoptimal/ddogleg |
| `org.deepboof` | `io:0.5.2`, `learning:0.5.2`, `main:0.5.2`, `models:0.5.2` | Apache-2.0 | project licence | https://github.com/lessthanoptimal/DeepBoof |
| `org.ejml` | `ejml-cdense:0.43.1`, `ejml-core:0.43.1`, `ejml-ddense:0.43.1`, `ejml-dsparse:0.43.1`, `ejml-fdense:0.43.1`, `ejml-fsparse:0.43.1`, `ejml-simple:0.43.1`, `ejml-zdense:0.43.1` | Apache-2.0 | project licence | https://github.com/lessthanoptimal/ejml |
| `org.georegression` | `georegression:0.27.0` | Apache-2.0 | project licence | https://github.com/lessthanoptimal/GeoRegression |
| `org.jetbrains` | `annotations:23.0.0`, `markdown:0.7.3`, `markdown-jvm:0.7.3` | Apache-2.0 | project licence | https://github.com/JetBrains/java-annotations, https://github.com/JetBrains/markdown |
| `org.jetbrains.androidx.lifecycle` | `lifecycle-common:2.8.4`, `lifecycle-runtime:2.8.4`, `lifecycle-runtime-compose:2.8.4`, `lifecycle-runtime-compose-desktop:2.8.4`, `lifecycle-viewmodel:2.8.4` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.compose.animation` | `animation:1.8.2`, `animation-core:1.8.2`, `animation-core-desktop:1.8.2`, `animation-desktop:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.compose.annotation-internal` | `annotation:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.compose.collection-internal` | `collection:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.compose.desktop` | `desktop:1.8.2`, `desktop-jvm:1.8.2`, `desktop-jvm-windows-x64:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform |
| `org.jetbrains.compose.foundation` | `foundation:1.8.2`, `foundation-desktop:1.8.2`, `foundation-layout:1.8.2`, `foundation-layout-desktop:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.compose.material` | `material:1.8.2`, `material-desktop:1.8.2`, `material-icons-core:1.7.3`, `material-icons-core-desktop:1.7.3`, `material-icons-extended:1.7.3`, `material-icons-extended-desktop:1.7.3`, `material-ripple:1.8.2`, `material-ripple-desktop:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.compose.runtime` | `runtime:1.8.2`, `runtime-desktop:1.8.2`, `runtime-saveable:1.8.2`, `runtime-saveable-desktop:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.compose.ui` | `ui:1.8.2`, `ui-backhandler:1.8.2`, `ui-backhandler-desktop:1.8.2`, `ui-desktop:1.8.2`, `ui-geometry:1.8.2`, `ui-geometry-desktop:1.8.2`, `ui-graphics:1.8.2`, `ui-graphics-desktop:1.8.2`, `ui-text:1.8.2`, `ui-text-desktop:1.8.2`, `ui-tooling-preview:1.8.2`, `ui-tooling-preview-desktop:1.8.2`, `ui-unit:1.8.2`, `ui-unit-desktop:1.8.2`, `ui-util:1.8.2`, `ui-util-desktop:1.8.2` | Apache-2.0 | project licence | https://github.com/JetBrains/compose-multiplatform-core |
| `org.jetbrains.kotlin` | `kotlin-stdlib:2.1.21`, `kotlin-stdlib-jdk7:2.1.21`, `kotlin-stdlib-jdk8:2.1.21` | Apache-2.0 | project licence | https://github.com/JetBrains/kotlin |
| `org.jetbrains.kotlinx` | `atomicfu:0.23.2`, `atomicfu-jvm:0.23.2`, `kotlinx-collections-immutable:0.3.8`, `kotlinx-collections-immutable-jvm:0.3.8`, `kotlinx-coroutines-bom:1.8.0`, `kotlinx-coroutines-core:1.8.0`, `kotlinx-coroutines-core-jvm:1.8.0`, `kotlinx-coroutines-swing:1.8.0`, `kotlinx-datetime:0.5.0`, `kotlinx-datetime-jvm:0.5.0`, `kotlinx-serialization-bom:1.6.3`, `kotlinx-serialization-core:1.6.3`, `kotlinx-serialization-core-jvm:1.6.3`, `kotlinx-serialization-json:1.6.3`, `kotlinx-serialization-json-jvm:1.6.3` | Apache-2.0 | POM | https://github.com/Kotlin |
| `org.jetbrains.skiko` | `skiko:0.9.4.2`, `skiko-awt:0.9.4.2`, `skiko-awt-runtime-windows-x64:0.9.4.2` | Apache-2.0 | project licence | https://github.com/JetBrains/skiko |
| `org.jsoup` | `jsoup:1.17.2` | MIT | jar metadata | https://github.com/jhy/jsoup |
| `org.rauschig` | `jarchivelib:1.2.0` | Apache-2.0 | jar metadata | https://github.com/thrau/jarchivelib |
| `org.slf4j` | `slf4j-api:2.0.12`, `slf4j-simple:2.0.12` | MIT | jar metadata | https://github.com/qos-ch/slf4j |
| `org.yaml` | `snakeyaml:2.2` | Apache-2.0 | jar metadata | https://bitbucket.org/snakeyaml/snakeyaml |
| `uk.co.caprica` | `vlcj:4.8.3`, `vlcj-natives:4.8.3` | GPL-3.0-or-later | jar metadata | https://github.com/caprica/vlcj |
| `xml-apis` | `xml-apis:1.4.01`, `xml-apis-ext:1.3.04` | Apache-2.0 (with the W3C and SAX public domain notices) | project licence | https://xerces.apache.org/xml-commons/ |

## 5. Build tools

Not part of the app, used to build it: Gradle (Apache-2.0), the Kotlin compiler (Apache-2.0), the Compose
Multiplatform Gradle plugin (Apache-2.0), GHC and cabal (BSD-3-Clause), cmake (BSD-3-Clause), the Ubuntu 22.04
build image (`Dockerfile.build`, its packages under their own licences).

## 6. How to update this list

After a dependency change, run the Gradle command of section 4, compare the modules with the table and check the
licence of every new module against section 2. A component whose licence is not compatible with AGPL-3.0 must not be
added.
