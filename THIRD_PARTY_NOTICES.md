# Third-party notices

This file accompanies Combatant's source-level credits. File-level provenance headers identify adapted code where applicable.

## Discord Social SDK 1.11.25943

Combatant includes unmodified release libraries from Discord Inc. under
`assets/combatant/discord/natives/` and their open source disclosures in
`assets/combatant/discord/License-Notices.txt`. The SDK is distributed separately through the
[Discord Developer Portal](https://discord.com/developers/applications).

## GearDiff 1.3.0 for Minecraft 26.3

Combatant adapts the equipment attribute math, gear comparison logic, tooltip
layout and localized tooltip strings from Fabric GearDiff 1.3.0 by FNT_1 under
the MIT License. The adapted comparison code lives in `combatant.client.compat.geardiff`,
shared attribute projection utilities live in `combatant.client.util.item`,
and both are rewritten for Combatant's tooltip, settings and runtime lifecycle; the
original mod metadata, entrypoint, config loader and nested JAR are not
distributed. Combatant's existing `geardiff` subsystem settings remain the
configuration source. Source artifact:
https://www.curseforge.com/minecraft/mc-mods/geardiff/files/9864751
SHA-256: `9042ff37a165c18cc07b2171997bcbea0f519c215d7a55098cab06a37b2b4a40`.
License: `THIRD_PARTY_LICENSES/GearDiff-MIT.txt` (Copyright (c) 2026 FNT_1).

## AppleSkin 3.0.10 for Minecraft 26.3

Combatant adapts AppleSkin 3.0.10 by squeek502 under the Unlicense. Adapted
parts include the food/saturation/exhaustion/health-increment calculations, the
food tooltip and HUD overlay layout, the food debug statistics, and the
client/server synchronization flow including the compatible
`appleskin:saturation`, `appleskin:exhaustion` and
`appleskin:natural_regeneration` payload identifiers and codecs. The rewritten
implementation lives in `combatant.client.features.food` and Combatant-owned
mixins; the original mod metadata, entrypoints, config loader, GUI classes and
nested JAR are not distributed. Combatant's `food` subsystem config reads the
previous `subsystems/appleskin.json` values when its own file is absent. Two unmodified textures from the
AppleSkin artifact are copied into `assets/combatant/textures/`:
`icons.png` (256×256, SHA-256
`6301a0b572f0e4bf84b5ac82ee83352e2e6f953397f8ab487c6a5268fac9bd3d`) and
`gui/sprites/tooltip_hunger_outline.png` (9×9, SHA-256
`e1cc688809f21242d873a130fc4e204d765ca15aae89f116635d3ad6efd722c3`); both are
copied unchanged under the same Unlicense terms as the source artifact.
Source: https://github.com/squeek502/AppleSkin
Artifact: https://cdn.modrinth.com/data/EsAfCjCV/versions/PHjDtQay/appleskin-fabric-mc26.3-3.0.10.jar
Upstream SHA-1: `3d19e40c5f97186857db98e622c01c2cd0030497`.
License: `THIRD_PARTY_LICENSES/AppleSkin-Unlicense.txt`.

## Lucide icons

Combatant uses Lucide SVG icons throughout its interface, bundled under
`assets/combatant/svg/`. Lucide is licensed under ISC, with Feather-derived
icons retaining their MIT notice.
Source: https://github.com/lucide-icons/lucide
Licenses: `THIRD_PARTY_LICENSES/Lucide-ISC-and-Feather-MIT.txt`.
The added `apple.svg` is from Lucide 0.468.0:
https://github.com/lucide-icons/lucide/blob/0.468.0/icons/apple.svg
Its release notice is retained in `THIRD_PARTY_LICENSES/Lucide-ISC.txt`.

## Entity-Icons mob icon sheet

Combatant bundles the 16×16 mob face sprite sheet from Entity-Icons,
commit `37fa10f1ed7b106dd52800fcb434d97b0d9745e3` (Simplexity-Development),
under CC0 1.0 Universal. The unmodified sheet is stored as
`assets/combatant/textures/hud/entities/mob_icons.png` (208×240, SHA-256
`8652252c53bbfac55849dbde0dcb6a37bddf0a1cb9a76179c4c6923536c76d18`)
and exposed through `EntityIcons` as a shared entity-portrait source for
Combatant UI; TargetHUD is one consumer and no longer depends on Xaero's
atlas for mob faces.
Source: https://github.com/Simplexity-Development/Entity-Icons
License: `THIRD_PARTY_LICENSES/Entity-Icons-CC0-1.0.txt`.

## ambientCG UI material textures

Combatant bundles packed derivatives of ambientCG Metal027, Plastic012B, Metal032,
Metal061B and Porcelain001 (supplied 2K PNG sets), under CC0 1.0 Universal.
Source URLs, input SHA-256 fingerprints, channel layouts and conversion details:
`tools/materials/README.md` and `tools/materials/SOURCE_AUDIT.md`.
License: `THIRD_PARTY_LICENSES/ambientCG-CC0-1.0.txt`.
Runtime files: `assets/combatant/textures/ui/pbr/{graphite,soft_touch,satin_titanium,brushed_metal,ceramic}/*.ktx`.

## GFBS-glTF 1.5.1

Combatant includes source adapted from GFBS-glTF 1.5.1, commit `8906d4083c23b5d5bbf5191a0555d149a5272900`.
Copyright (c) 2026 LytharaLab. Licensed under MIT.
See `THIRD_PARTY_LICENSES/GFBS-glTF-MIT.txt`.

## JglTF 2.0.4

Combatant bundles JglTF parsing/model libraries by Marco Hutter / javagl.de.
Licensed under MIT. See `THIRD_PARTY_LICENSES/JglTF-MIT.txt`.

## Jackson 2.13.x

JglTF and the adapted glTF importer use Jackson JSON components.
Jackson is licensed under Apache License 2.0. See `THIRD_PARTY_LICENSES/Jackson-Apache-2.0.txt`.

Additional third-party components and provenance are documented in `CREDITS.md` and the existing files under `THIRD_PARTY_LICENSES/`.

## liquidGL 3.0.0

Combatant's reactive glass optics adapt the SDF deformation, edge-factor and refraction logic from
liquidGL 3.0.0, commit `88f681ab7035fd55b04f63edff1841e32c4199e9`, `scripts/liquidGL.js`.
Copyright (c) NaughtyDuk. Source code is licensed under MIT. No liquidGL assets are included.
See `THIRD_PARTY_LICENSES/liquidGL-MIT.txt`.

## Khronos glTF Sample Assets — BoomBox dev fixture

`dev/resources/assets/combatant/models/dev/boombox.gltf` and its associated buffer and textures
are the Khronos BoomBox sample asset. They are public-domain/CC0 material and are included only
in the development source set for imported PBR geometry testing.
Source: https://github.com/KhronosGroup/glTF-Sample-Assets/tree/main/Models/BoomBox

## Adobe Source Sans 3

Combatant bundles Source Sans 3 Regular and Semibold, version 3.046.
© 2010 – 2021 Adobe (http://www.adobe.com/), with Reserved Font Name ‘Source’
Licensed under SIL OFL 1.1; see `THIRD_PARTY_LICENSES/SourceSans3-OFL-1.1.txt`.
Runtime files: `assets/combatant/font/source_sans3_{regular,semibold}.ttf`.
# Accurate Block Placement: Reborn

Accurate placement in NoDelay and the reference test fixtures contain code derived
from Accurate Block Placement: Reborn, commit
`f9f1acfbb58add990ca43b778a700a4eacda38ea`.
Copyright (c) 2023 schwar; (c) 2023 KadTheHunter; (c) 2022 Flourick; (c) 2019 Clayborn.
Upstream: https://github.com/KadTheHunter/AccurateBlockPlacement-Reborn
License: MIT. Full original notice:
`THIRD_PARTY_LICENSES/AccurateBlockPlacement-Reborn-MIT.txt`.
