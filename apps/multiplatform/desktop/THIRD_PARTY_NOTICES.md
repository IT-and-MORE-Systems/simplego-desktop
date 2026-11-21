# Third-party notices (desktop app)

SimpleGo is a fork of SimpleX Chat and is licensed under AGPL-3.0.

## Fonts: Inter and Space Grotesk

The desktop app uses two fonts, both under the SIL Open Font License,
Version 1.1. They are bundled with the app, never loaded from the network,
and not modified. The license texts are shipped inside the app's jar under
`licenses/` (from `common/src/desktopMain/resources/licenses/`).

- Inter 3.019 (`common/src/commonMain/moko-resources/fonts/Inter-*.ttf`, the
  font of the upstream SimpleX Chat app). Source: https://github.com/rsms/inter,
  release 3.19. Copyright (c) 2016-2020 The Inter Project Authors. License
  text: `licenses/Inter-LICENSE.txt` (the `LICENSE.txt` of tag `v3.19`).
- Space Grotesk 2.000, variable font with the weight axis 300 to 700
  (`common/src/desktopMain/moko-resources/fonts/SpaceGrotesk-Variable.ttf`,
  the original `fonts/ttf/SpaceGrotesk[wght].ttf`, file renamed; the same file
  as `common/src/androidMain/res/font/space_grotesk.ttf`). Source:
  https://github.com/floriankarsten/space-grotesk, commit
  03507d024a01282884232081fc6011c09ff4e849. Copyright 2020 The Space Grotesk
  Project Authors. License text: `licenses/SpaceGrotesk-OFL.txt` (the `OFL.txt`
  of this commit).
