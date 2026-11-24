# Third-party notices

SENTINEL X is a fork of SimpleX Chat and is licensed under AGPL-3.0. The Android
app additionally contains resources derived from the GrapheneOS fork of the AOSP
ExactCalculator app, which is licensed under the Apache License, Version 2.0.

- Source: https://github.com/GrapheneOS/platform_packages_apps_ExactCalculator
- Commit: 15cd49cc3c6ee83329b4f76ac5b261f201eaf7bc
- License: Apache License, Version 2.0. The original NOTICE file, including the
  full license text, is in `licenses/ExactCalculator-NOTICE.txt`.
- Copyright (C) The Android Open Source Project. Launcher icon Copyright (C) 2021 Google Inc.

| File in this repository (under `src/main/res/`) | Original file | Changes |
|---|---|---|
| `drawable/calc_launcher_foreground.xml` | `res/drawable/ic_launcher_foreground.xml` | file renamed, content unchanged |
| `drawable/calc_notification_icon.xml` | `res/drawable/ic_launcher_foreground.xml` | notification icon: the same path at 24 dp without the launcher scaling, filled white |
| `mipmap-anydpi-v26/calc_launcher.xml` | `res/mipmap-anydpi/ic_launcher.xml` | renamed, resource references adapted |
| `mipmap-anydpi-v26/calc_launcher_round.xml` | `res/mipmap-anydpi/ic_launcher_round.xml` | renamed, resource references adapted |
| `values/calc_launcher_colors.xml` | `res/values/ic_launcher_background.xml` | color renamed |
| `values*/calc_strings.xml` (86 languages) | `res/values*/strings.xml`, string `app_name` only | string renamed to `calculator_label` |

## Calculator module (`apps/multiplatform/calculator`)

The calculator that the app opens with is the GrapheneOS fork of the AOSP
ExactCalculator, built as the Android library module `calculator`, together
with the `crcalc` library it uses. The Java package names are unchanged
(`com.android.calculator2`, `com.hp.creals`).

- Source: https://github.com/GrapheneOS/platform_packages_apps_ExactCalculator,
  branch `17`
- Commit: 15cd49cc3c6ee83329b4f76ac5b261f201eaf7bc (same as above)
- ExactCalculator: Apache License, Version 2.0, Copyright (C) The Android Open
  Source Project. NOTICE: `licenses/ExactCalculator-NOTICE.txt` (identical to
  the `NOTICE` file of this commit).
- crcalc (`crcalc/src/com/hp/creals`): Apache License, Version 2.0, Copyright
  (C) 2015 The Android Open Source Project, and the Silicon Graphics and
  Hewlett-Packard notices it contains. License files:
  `licenses/crcalc-LICENSE.txt` and `licenses/crcalc-COPYRIGHT.txt` (the
  original `crcalc/LICENSE` and `crcalc/COPYRIGHT.txt`).

| File in `calculator/src/main/` | Original file | Changes |
|---|---|---|
| `java/com/android/calculator2/*.java` | `src/com/android/calculator2/*.java` | copied; the files below are modified |
| `java/com/hp/creals/*.java` | `crcalc/src/com/hp/creals/*.java` | copied, unchanged |
| `res/**` | `res/**` | copied; the files below are modified |
| `assets/licenses.html` | `assets/licenses.html` | copied, unchanged |
| `AndroidManifest.xml` | `AndroidManifest.xml` | library manifest: no application attributes, no launcher intent filter, no activity label, activities not exported |
| `java/com/android/calculator2/Calculator.java` | same | switch statements on resource ids replaced by if/else (resource ids are not constant in a library module); calls of the formula hook in `redisplayFormula()` and `onEquals()`; the areas of the formula hook passed to it in `redisplayFormula()` and `onResume()`; the label of the decimal point button taken from `KeyMaps` and updated in `onResume()`; outside setup mode the display below the status bar, the main layout above the navigation bar and the history between both bars where Android draws edge to edge (`applySystemBarInsets()`); the base context in the system language (`attachBaseContext()`, `SystemLocale`); the formula hook's areas also updated in `setState()`, with the formula the display shows (`displayedFormula()`) |
| `java/com/android/calculator2/KeyMaps.java` | same | switch statements on resource ids replaced by if/else; the decimal point of the output taken from the same locale as the digit grouping instead of the label of the decimal point button |
| `java/com/android/calculator2/CalculatorExpr.java`, `CalculatorFormula.java`, `CalculatorResult.java` | same | switch statements on resource ids replaced by if/else |
| `java/com/android/calculator2/DragLayout.java` | same | `setSystemGestureExclusionRects()` called through `ViewCompat` (API 29 and later only) |
| `java/com/android/calculator2/Licenses.java` | same | the base context in the system language (`attachBaseContext()`, `SystemLocale`) |
| `java/com/android/calculator2/SystemLocale.java` | none | added for SENTINEL X: the calculator activities in the language of the phone, base context and default locale, never the app language of the messenger |
| `java/com/android/calculator2/FormulaHook.java` | none | added for SENTINEL X: hook interface through which the app receives the formula on "=" and fills the areas above and below the display |
| `res/layout/activity_calculator_port.xml`, `activity_calculator_land.xml`, `activity_calculator_tablet_port.xml` | same | the two areas of the formula hook above and below the display |
| `res/layout/formula_hook_area.xml` | none | added for SENTINEL X: an empty, hidden area of the formula hook |
| `res/values*/strings.xml` (86 files) | same | string `app_name` removed, `no_history` renamed to `empty_history`, so that they do not clash with the messenger's strings |
| `res/layout/empty_history_view.xml` | same | reference to `empty_history` |

Each modified file carries a "Modified for SENTINEL X" line under its license
header.

## Argon2kt and the Argon2 reference implementation

The unlock code is hashed with Argon2id through the library argon2kt, a JNI
wrapper around the reference C implementation of Argon2. The app contains its
native libraries `libargon2jni.so` and `libargon2native.so` (arm64-v8a).

- argon2kt: `com.lambdapioneer.argon2kt:argon2kt:1.6.0` from Maven Central,
  source https://github.com/lambdapioneer/argon2kt, tag `v1.6.0` (commit
  226d943ad1c6344a049c08a437e09688ceb07929). MIT License, Copyright (c)
  Daniel Hugenroth. License text: `licenses/argon2kt-LICENSE.txt`.
- Argon2 reference implementation (bundled in argon2kt as
  `lib/src/main/cpp/argon2`): Copyright 2015 Daniel Dinu, Dmitry
  Khovratovich, Jean-Philippe Aumasson and Samuel Neves, available under the
  Creative Commons CC0 1.0 License/Waiver or the Apache License 2.0, at the
  user's option; used here under the Apache License 2.0 (license text in
  `licenses/ExactCalculator-NOTICE.txt`).
- Not modified.

## Fonts: Inter and Space Grotesk

The setup assistant, the calculator display in setup mode and the "SENTINEL X"
wordmark on the empty chat list use two fonts, both under the SIL Open Font
License, Version 1.1. They are not modified.

- Inter 3.019 (`common/src/commonMain/moko-resources/fonts/Inter-*.ttf`, the
  font of the upstream SimpleX Chat app, which the setup reuses). Source:
  https://github.com/rsms/inter, release 3.19. Copyright (c) 2016-2020 The
  Inter Project Authors. License text: `licenses/Inter-LICENSE.txt` (the
  `LICENSE.txt` of tag `v3.19`).
- Space Grotesk 2.000, variable font with the weight axis 300 to 700
  (`common/src/androidMain/res/font/space_grotesk.ttf`, the original
  `fonts/ttf/SpaceGrotesk[wght].ttf`, file renamed). Source:
  https://github.com/floriankarsten/space-grotesk, commit
  03507d024a01282884232081fc6011c09ff4e849. Copyright 2020 The Space Grotesk
  Project Authors. License text: `licenses/SpaceGrotesk-OFL.txt` (the
  `OFL.txt` of this commit).
