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
| `mipmap-anydpi-v26/calc_launcher.xml` | `res/mipmap-anydpi/ic_launcher.xml` | renamed, resource references adapted |
| `mipmap-anydpi-v26/calc_launcher_round.xml` | `res/mipmap-anydpi/ic_launcher_round.xml` | renamed, resource references adapted |
| `values/calc_launcher_colors.xml` | `res/values/ic_launcher_background.xml` | color renamed |
| `values*/calc_strings.xml` (86 languages) | `res/values*/strings.xml`, string `app_name` only | string renamed to `calculator_label` |
