# Combatant 0.4.3 — Session Changelog

This changelog records only work that was finished and verified during this session. Items still in progress are intentionally excluded and will be appended once they are complete and tested.

---

## 1. Build Speed and Packaging Pipeline

### FastJarPacker (new build-logic engine)
- Added [`FastJarPacker.java`](src/modules/build-logic/src/main/java/combatant/build/FastJarPacker.java), a JDK-only JAR packer with two entry points:
  - `recompressJarParallel(File jarFile, File cacheDir, int compressionLevel)` — parallel level-9 recompression with content-addressed SHA-256 cache for large entries, parallel small-entry compression batches, ZIP64 support, manifest-first ordering, timestamp/CRC/size preservation, and full post-write validation before atomic replacement.
  - `repackReleaseJarRaw(File inputJar, File outputTempJar, Set<String> dropEntries, Map<String, byte[]> replaceEntries, Map<String, byte[]> extraEntries, int compressionLevel)` — parses the central directory directly and raw-copies retained entries' compressed payloads without inflating or re-deflating, sorting deterministically and deflating only replaced/generated entries.
- Added marker plugin `combatant.jar-packer` in [`combatant.jar-packer.gradle`](src/modules/build-logic/src/main/groovy/combatant.jar-packer.gradle) and JUnit 5 test setup in [`build.gradle`](src/modules/build-logic/build.gradle).
- Added `src/modules/build-logic/.gitignore` exceptions so `combatant/build/` source folders remain trackable despite the root `build/` ignore rule.
- Added [`FastJarPackerTest.java`](src/modules/build-logic/src/test/java/combatant/build/FastJarPackerTest.java) with 8 JUnit 5 tests covering manifest ordering, directory/zero-byte entries, UTF-8 names, small/large compressible and random payloads, cache misses/hits, zero-byte cache repair, missing-manifest cleanup, raw release replacement/extra behavior, data descriptors and ZIP64 inputs/outputs, cache key separation, and a 10 MB stress/no-leak test. All **8/8 tests pass via Gradle**.
- Verified on a real copy of the 190 MB Combatant JAR:
  - Cold recompression: **12.27 s**
  - Cache-hit recompression: **1.4–1.8 s**
  - Raw release copy: **0.26–0.31 s**
  - All **549,596,758 bytes** of 9,414 files verified byte-identical through `ZipFile`, `JarFile`, and `JarInputStream`.
- Wired into [`build.gradle`](build.gradle):
  - `:jar` now calls `FastJarPacker.recompressJarParallel` using a persistent `.gradle/combatant/jar-packer-cache` directory instead of single-threaded level-6 then level-9 recompression.
  - Logs cache hit counts and elapsed milliseconds.
- Wired into [`release-distributions.gradle`](gradle/release-distributions.gradle):
  - All `releaseFull` and six `releaseSlim*` profiles now raw-copy compressed entries through `FastJarPacker.repackReleaseJarRaw`.
  - Only replaced `unicode_fallback.json`, generated `distribution.properties`, and `release-manifest.json` are freshly compressed.
  - Added a root-project closure bridge (`rootProject.ext.combatantRepackReleaseJarRaw`) because applied Gradle scripts compile in a separate classloader from build-logic plugin classes; verified by running all seven release profiles.
  - Fixed slim profile pruning so dropped platform entries are actually passed to `FastJarPacker.repackReleaseJarRaw` (caught by post-write slim verification before commit); all seven release profiles now build and self-verify in **11 s** with FastJarPacker raw copy.
- Updated [`gradle.properties`](gradle.properties):
  - Increased JVM heap/metaspace to `-Xmx4g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8`.
  - Enabled `org.gradle.caching=true` and `org.gradle.vfs.watch=true`.
  - Kept `org.gradle.parallel=false` after a real build showed project scripts resolve cross-project configurations during task execution and require the exclusive lock.

### Incremental verification tasks
- Added persisted output stamps so unchanged verification tasks become `UP-TO-DATE` instead of re-running every build:
  - `verifyUniformSourceBoundary`
  - `verifyBundledGeckoLib`
  - `verifyComponentDeclarations`
  - `verifyResourcePackaging`
  - `verifyBundledModules`
  - `verifySvgMsdfToolIsolation`
  - `verifyModuleBoundaries`
  - `verifyUiApiContract` (in [`gradle/ui-authoring-contract.gradle`](gradle/ui-authoring-contract.gradle))
- Confirmed by actual build output: `verifyUiApiContract UP-TO-DATE` and `verifyUniformBindingContracts UP-TO-DATE`, with targeted test build completing in **39 s**.

---

## 2. JAR Size Reduction and Release Distribution Improvements

### Universal, full, and slim JARs
- Packaged JARs now exclude non-runtime `assets/combatant/**/*.d.ts` declarations while keeping sources for `verifyUiApiContract`.
- Packaged JARs now exclude `META-INF/maven/**`.
- `verifyResourcePackaging` enforces those exclusions so declarations/Maven metadata cannot leak back in.
- Base release profiles correctly prune `assets/combatant/font/unicode/noto_sans_cjk_sc.ttf` from `combatantBaseFontOptionalPrefixes`/`combatantBaseFontOptionalEntries`.
- Base release artifacts rewrite `unicode_fallback.json` from 21 providers to the required 20 providers without touching source resources.
- Release profile report coverage classification fixed (`base`, `cjk`, `full`).
- Every release JAR runs post-write self-verification (manifest first, Multi-Release manifest, required metadata, no leaked `.d.ts`/`META-INF/maven`, no dead entries, native/font/fallback integrity).

### Measured artifact sizes
| Artifact | Size | Change vs baseline |
| --- | ---: | ---: |
| `combatant-0.4.2.jar` (universal) | 181.05 MiB (189,844,949 B) | −4.49 MiB (−4.71 MB) |
| `combatant-0.4.3-full.jar` | 180.29 MiB (189,046,472 B) | −5.26 MiB (−5.51 MB) |
| `combatant-0.4.3-slim-windows-x86_64-base.jar` | 60.32 MiB (63,253,965 B) | −125.23 MiB (−67.5%) |
| `combatant-0.4.3-slim-linux-arm64-base.jar` | 59.46 MiB (62,350,834 B) | −126.08 MiB (−68.0%) |
| `combatant-0.4.3-slim-linux-x86_64-base.jar` | 65.31 MiB (68,480,222 B) | −120.24 MiB (−64.8%) |
| `combatant-0.4.3-slim-macos-arm64-base.jar` | 67.06 MiB (70,322,216 B) | −118.48 MiB (−63.9%) |
| `combatant-0.4.3-slim-macos-x86_64-base.jar` | 68.91 MiB (72,260,779 B) | −116.64 MiB (−62.9%) |
| `combatant-0.4.3-slim-android-arm64-base.jar` | 69.72 MiB (73,107,274 B) | −115.83 MiB (−62.4%) |

---

## 3. Repository Cleanup and Asset Optimization

### Removed clutter and dead files (10.67 MB total)
- Deleted 1.83 MB of untracked/root clutter: 9 `*.log` files, `logs/`, `.omg/`, stale root `profiler-agent/` and `registry-processor/` build-output directories, and empty `docs/`.
- Deleted 29 tracked dead/duplicate files:
  - 8 orphaned particle PNGs under `src/main/resources/assets/combatant/textures/particles/` (2.23 MiB packaged savings).
  - 6 unreferenced WAV sound files (0.96 MiB).
  - 3 orphan textures plus `icons2.ttf`.
  - 7 corrupt 2-byte `img-readme/*_old.png` placeholders.
  - 3 byte-identical duplicate MSDF binaries under `tools/msdf/`.
  - Retired `SHADERPACK_PATCHES.md`.
- Removed stale Iris/shaderpack references from [`README.md`](README.md).

### Lossless PNG optimization
- Re-encoded **43 live PNGs** in place (−521.7 KB total), verified bit-exact for pixels/mode/RGBA/IHDR.
- Removed 171.5 KB of trailing garbage after `IEND` in `capture2.png`.

### Git hygiene
- Hardened [`.gitignore`](.gitignore): fixed malformed `/!new_temp_assets/` and added `*.log.gz`, `*.orig`, `*.rej`, `*.bak`, `*.tmp`, `*.swp`, `*.swo`, `*~`, `*.class`, `*.hprof`.
- `git diff --check` is clean; CRLF line endings preserved.

---

## 4. Client Performance Improvements

### UI runtime and scripting
- Optimized 21 UI API and HUD script files, including `animation.js`, `backdrop-blur.js`, `collection.js`, `collection-view.js`, `control.js`, `dependency_tracking.js`, `gradient.js`, `interaction.js`, `layout.js`, `motion.js`, `paint.js`, `style-cascade.js`, `theme.js`, `ui.js`, Spectrum 2 kit modules, HUD widgets (`compact_stat.js`, `inventory_panel.js`, `list_panel.js`, `panel_base.js`, `statistics_panel.js`, `tooltip_panel.js`), ClickGUI workspaces, map settings, preview models, Litematica settings, and schematic workspace.
- Fixed dependency ordering regression in `dependency_tracking.js` to preserve first-read insertion order.
- Capped `interaction.js` `COLOR_CACHE` at 2,048 entries to bound isolate heap growth on dynamic colors.
- Preserved raw authored `_fontSizeBase` in `panel_base.js` before applying minimum scale clamping.
- Verified Node UI compiler/contract suite: **287/287 passing**, strict style parity OK.
- Added/updated UI contract scenes and **1,157 strict authoring assertions** across 22 scenes.

### Rendering, RHI, text, and post-processing
- Optimized rendering engine hot paths across GL/Vulkan backends, uniform allocation, draw-batch planning, pass binding caches, scissor planning, and `Std430Writer` reuse.
- Optimized UI rendering: `OrderedUiBatcher`, `RenderEngine` UI batching, `LayoutRender2D`, `UiGlassEncoder`, `UiPassCompiler`, `UiReactiveVisual`, `UiTextRenderer`, `UiTextNodeRenderer`, and UI color parsing cache (with dedicated tests).
- Optimized text pipeline: `CustomTextRenderer`, `LanguageFallbackTextRenderer`, `MsdfFont`, `ShapingFrameCache`, `OpenTypeShaper`, `TextEffectSpec`, and temporal motion state/tracker.
- Optimized post-processing backends and graph: `PostProcessManager`, `PostProcessGraph`, Depth of Field compute, separable mask blur compute, TAA backend/pass, temporal motion blur backend.
- Optimized 3D rendering helpers: `Renderer3D`, `MeshBuilder` capacity reuse, scissor/clip functions, render warp projection.
- Added focused tests for `MeshBuilder` capacity, `BatchBindingsFastPath`, `Std430WriterReuse`, `TemporalMotionTracker`, `ShapingFrameCacheReuse`, `TextEffectSpec`, `UiColorParseCache`, `UiTextRendererCache`, `UiReactiveVisual`.

### Visual / ESP modules
- Optimized hot in-world visual and ESP modules: `TargetESP`, `Skeleton`, `SoundESP`, `HoleESP`, `JumpCircles`, `StorageESP`, `Crosshair`, `Trails`, and `KillEffect`.
- Added focused tests: `TargetESPTorusTest`, `HoleESPFadeTest`, `JumpCirclesTransitionTest`, `SoundESPAlphaTest`, `StorageESPScaleTest`, `KillEffectDetectionTest`.

### Client utilities, parsers, and configuration
- Optimized module/config/error infrastructure: `ModuleExtensionManager`, `ModuleManager`, `ConfigSerializer` (single-parse JSON5), `ConfigValue`, `ConfigProfileBinaryCodec`, `ConfigProfileChangeSet`, `ConfigProfileStorage`, `ConfigServerBindings`, `FailureIsolation`, `FailureRegistry`, `DebugLog`.
- Optimized PvP/status-effect/combat utilities and parsers: `PvpState`, `PvpTracker`, `PvpTextPatternUtil`, `PvpChatParser`, `PvpOverlayParser`, `PvpTabParser`, `StatusEffectTracker`, `StatusEffectView`, `StatusEffectInference`, `ItemUseCooldowns`, `CooldownManager`, `GearAttributeMath`, `ChatSpamHeuristics`, `BlockAimResolver`.
- Optimized network/player helpers: `BacktrackController`, `BlinkManager`, `FakeLagController`, `WaypointStore`.
- Added focused tests for each of the above (config profile storage/diff/change sets, server bindings auto-save poll, command doc sync, packet dispatch order, module extension snapshots, backtrack queue, blink gating, waypoint store, status effect inference/tracking, PvP parsers/cooldowns).

---

## 5. UI/UX Improvements

### ClickGUI and workspaces
- Upgraded ClickGUI search, input events, renderer, editor state, module category/menu screens, settings panel/components, diff panels, configuration profile cards/diff panel, unified setting renderer, error view, and picker state.
- Added/upgraded scripted ClickGUI workspaces: `config_assignments`, `map_settings`, `relations_workspace`, `settings_panel`, and `theme_preview`.
- Upgraded 7 scripted workspaces plus `MapInfoOverlay`, `XaeroMapSettingsPanel`, `XaeroMapUiRenderer`, and `XaeroMapWaypointEditor`.
- Added language-revision-aware map text caches: `XaeroMapTextCache` tracks `SettingI18n.languageGeneration()` and Minecraft language code; `DrawerMotion.hiddenLabel(...)` invalidates on `Fonts.generation()` changes.

### HUD
- Reworked and optimized draggable/non-draggable HUD elements: `HudRenderUtil`, `DraggableHudElementRegistry`, `HudDragOverlay`, `DynamicIsland`.
- Upgraded five compact HUD widgets: `Fps`, `Memory`, `Ping`, `SpeedBps`, `Tps`, plus `CompactHudStatModel`.
- Upgraded scripted HUD panels: `ScriptedInventoryHudPanel`, `ScriptedListHudPanel`, `ScriptedStatisticsHudPanel` with dedicated cache/parity tests.
- Fixed 73FPS text overlap and Statistics panel bounds/animation issues.

### Main Menu, Chat, and Map
- Improved `CombatantMainMenuScreen`, `MainMenuBackdrop`, and `MainMenuHexTrail` (removed eager static config initialization for headless safety; navigation tests added).
- Upgraded BetterChat layout, rendering, search, scroll state, visor input/interaction, and message painter.
- Added `MainMenuNavigationTest`, BetterChat/Visor tests, and map overlay/waypoint editor tests.

---

## 6. Bug Fixes and Correctness Hardening

### Render/RHI/Text/Visuals adversarial review fixes (9 findings)
- Fixed private `TextCacheScope` leak in `MsdfFont`.
- Fixed pre-existing GL empty-scissor pipeline-tracking bug in `CombatantGlBackend`.
- Fixed stale-font retention in `ShapingFrameCache`.
- Fixed dynamically-packed SDF fade advance.
- Resolved the remaining GL/Vulkan/text/texture-cache edge cases from the audit across 12 production files with 26 focused JUnit tests and live OpenGL 4.3 state-restoration checks.

### UI runtime/JS API/util fixes (3 findings)
- `UiPassCompiler`: removed outer `DebugLog.isRenderThreadDebugEnabled()` guard so `DebugLog.renderThreadOnChange(...)` always updates history per contract.
- `interaction.js`: bounded color cache at 2,048 entries.
- `panel_base.js`: preserved raw `_fontSizeBase`.
- Moved `UiReactiveVisualTest` and `UiTextRendererCacheTest` onto the root test classpath.

### ClickGUI/HUD/Menu/Chat UX fixes (12 findings)
- Wired HUD Editor keyboard nudging and reset in `ClickGuiEditorScreen`.
- Fixed `Enter`/`Space` repeat toggle, `Ctrl+S` save, `F3+D` search clear, and Unicode text editing.
- Fixed `DynamicIsland` glow color and `ConfigProfilesComponent` diff save.
- Added emoji-editing and Statistics repeated-animation tests (46 focused JUnit tests passing).
- Fixed Xaero map cache invalidation and DrawerMotion font-generation invalidation.

### HUD drag / Pause menu / visual glitches
- Fixed pause menu `Disconnect` button remaining vanilla grey in Minecraft 26.4.1 by routing `DraftIconButton`/`SpriteIconButton` `DisplayState.TEXT_ONLY` through `BetterButtons.enqueueButton(...)` in `SpriteIconButtonMixin`.
- Fixed HUD glitching while dragged by projecting scissor, clip, and liquid-glass backdrop bounds through the active `RenderWarpStack` in `ScissorFunction`, `ClipFunction`, and `UiGlassEncoder`.
- Improved `HudDragOverlay.readout()` layout to avoid clashing with adjacent panels.
- Added `RenderWarpClipTest`.

### Module menu settings overlap fix
- Fixed `ModulesMenuScreen` rendering preview action buttons (`Tune visually — Self/Enemies/Friends/Staff/Other players`) at the same Y coordinate as the first settings rows, which caused the screenshot overlap bug.
- Added a top-offset overload to `renderSettingRows(...)`; settings rows and hit boxes now start below the preview action block and scroll height includes both sections.
- Added regression test `topOffsetPlacesSettingsBelowPreviewActionsWithoutInflatingSettingTotal` in `ModulesMenuScreenSettingsClipTest`; **BUILD SUCCESSFUL** running that test class.

### PlayerModel shader styles (new feature)
- Added `PlayerModelShaderStyle` and `shader_style` setting with six options: **Vanilla**, **Neon Rim**, **Hologram**, **Frost**, **Ember**, **Prism**.
- Extended `RigPlayerLighting` std140 UBO from two vec4s (32 B) to three vec4s (48 B) in both Java and all GLSL consumers; legacy upload overloads default to Vanilla.
- Added shared shader include `shaders/entity/rig/player_style.glsl` and updated cutout/translucent/ShaderESP fragment shaders.
- Styles run on RGBA8 and RGBA16F/HDR cutout and translucent player rig pipelines, world rendering, visual preview, and first-person hands; Vanilla branch preserves existing shading.
- Deterministic per-player UUID variant offsets animation phase/hue; animation time derives from world game time + tick delta and pauses with the world.
- Added localized keys for English and Russian in `en_us.json` / `ru_ru.json`.
- Verified by `PlayerModelShaderStyleTest` (**9/9**) plus existing `PlayerModelDefaultsTest`, `PlayerModelAssetsTest`, `PlayerModelCatalogTest`, `HdrShaderTest`, `HdrPipelineVariantsTest`, `ShaderResourceGraphTest`, `ShaderUniformBindingsTest`, and `:verifyUniformBindingContracts`; shaderc compilation verified for OpenGL/Vulkan SDR and scene-linear defines.

### Earlier module and runtime fixes
- Removed `KillAura` Grim mode (setting, branches, helpers, tests, en_us/ru_ru keys) as a completed cleanup pass.
- Updated AntiCheat/movement test contracts and removed duplicate config index recording from `MainMenuBackdrop` (expected component config count updated to 425).
- Made `BlockItemMixin` public so `validateMixinStructure` resolves it.
- Fixed `UiReactiveVisualTest` initial target-change sample.

---

## 7. Follow-up Gameplay, UX, Settings and Correctness Fixes

### Grim `Post` flag / inventory slot switching fix
- Root-caused `Post` flags to failed hotbar switches: `InventorySwap.selectHotbar` returned false and forgot the target when the packet window was closed (post-movement, conflict, 30 ms movement gap, queued movement), while post-movement action gates were missing once the server slot already matched. Modules running at `END_CLIENT_TICK` or post-move extra ticks could leave the wrong item in hand and emit Attack/Use after movement.
- Added deferred selection state and pre-movement `reconcileServerSlot` in `InventorySwap`: blocked `selectHotbar`/`runHotbarUse` requests queue and send at the next allowed tick start before `gameMode.tick`/movement; manual scroll wins; server corrections/leases/restores cancel pending switches; dedup/guard behavior is preserved.
- Added post-movement gates to `runHotbarUse`, `executeOwned`, `useItem`, `swingHand`, `itemUseAvailable`, and `attackSlotReady`; `executeAfterInventorySwap` now honors failed `runHotbarUse` and swaps back instead of claiming success; `withHeldItem` uses `effectiveSelectedSlot()`.
- `FireworkUseController` main-hand readiness now uses `effectiveSelectedSlot()`; `ClickPearl` executes throws at the next pre-move `GameTickEvent` with 5-tick retry; `AutoFish` moved to `onGameTick`; `RightClickShield` handles deferred selection and restores on release.
- Added `InventorySlotTickOrderTest` with 8 regression tests covering post-move deferral, pre-move send, no post-move Attack/Use, restore dedup, confirmation/commit flow, manual scroll override, and full-tick Post/PacketOrderE/BadPacketsA invariants.

### InventoryMove Grim MultiActionsC fix
- Fixed `InventoryMove` GRIM mode so sneak-only clicks count as movement risk: physical movement/jump/sneak/sprint keys, current `keyPresses`, sprinting, item use, and the last server-held input packet are all considered.
- Pending clicks now release movement/sneak keys, block `MovementInputEvent`, and clear local player input so a stationary non-sneaking input state is sent; `flushHeldPackets()` is hard-gated on `PacketWindow.stationaryForClick()`. Overflow no longer sends raw clicks while at risk, NORMAL mode is unchanged, and keys are restored after safe flush/reset.
- `PacketWindow` now treats current sneak keys as blocking and exposes a clean server-input stationarity gate; added regression tests in `InventoryMoveSessionTest` and `PacketWindowTest` (sneak-only click, flush blocking, key release, overflow safety, normal path).

### NoStun Grim cobweb / FastBreak fix
- Root-caused Grim FastBreak to (1) `BlockInteractionPipeline` starting the next block within one tick of the previous finish, bypassing vanilla's 5-tick `destroyDelay` (causing repeated FastBreak START buffers), and (2) NoDelay defaults (Fast Break 50% + Break Cooldown) truncating web break timing and zeroing post-break delay.
- `BlockInteractionPipeline` now honors vanilla `destroyDelay` before a new target and swings per the mining plan; `NoStun` tracks the active Grim web target plus a 10-tick post-finish protection window (`ownsGrimWebBreak`, `shouldKeepGrimWebBreakTiming`); `NoDelay` skips Fast Break boost and `destroyDelay` zeroing only for NoStun-owned Grim web breaks.
- Added `NoStunWebTest` guard/window tests, `GrimNoStunWebBreakTimingTest` deterministic headless packet/tick simulation (START delay, predicted/real break duration, NoSwing, server STOP acceptance, negative controls for old bugs), and `NoDelayGrimWebInteractionTest`; 23/23 focused tests pass.

### ElytraFly Grim acceleration + UX polish
- Root-caused the lack of acceleration to the default 30 b/s target matching vanilla glide speed (~30.2 b/s), a proportional pitch controller that undershot higher targets, and rocket-cruise altitude logic fighting its own boost.
- Added a 40 b/s GRIM floor via `grimTargetSpeed`, PI speed-tracking pitch controller with deadband/anti-windup, rocket kick + recovery hysteresis, repeated relaunch cadence/cooldown respecting boost/dive/manual input, and near-ground level flight.
- UX pass: deterministic comfort rotation stepping (bounded pitch rate, no per-tick jitter, shortest-angle wrapping), smoothed automatic/manual pitch commands, reduced recovery altitude dip (18 blocks; 4 near terrain), terrain-aware dive caps and CONTROL early flare, `controlHoldAltitude` wired in GRIM, firework prep retry with 10-tick timeout and slot restore on cancel/stop/disable/mode/world resets.
- Added tests for 40 b/s floor, PI tracking, full tick-loop rocket cruise, EventSync ordering, bounded/mirrored comfort rotation, pitch smoothing/anti-windup, no-firework graceful degradation, manual responsiveness, CONTROL guards, and firework prep retry/cleanup; 26 tests in `ElytraFlyGrimTest`.

### Inventory settings revamp
- Reorganized the Inventory settings page with policy-dependent visibility (Legit delay only for LEGIT, strict delay/lock for GRIM_STRICT, queue/timeout only when capacity enabled, etc.) and preserved all persisted setting IDs/APIs.
- Made all four swap policies distinct (`VULCAN` now uses the stationary packet-window gate + movement lock, no inter-action delay; LEGIT/GRIM_STRICT gated pacing; NONE ungated).
- Wired previously dead `multitask` support for gated policies, enforced queue delay on all queue paths (`command`, `swapScreenSlots`, `enqueueInventoryAction`), added bounded queue capacity (0–16, default 8) and action timeout controls (10–60 ticks, default 30), normalized contradictory config values on load/save/set, and tuned default ranges (queue 1–3, wait 1–10).
- Added `InventoryConfigRevampTest` and `InventorySwapTuningTest`; 23/23 focused tests pass. Added EN/RU keys and updated Vulcan option label.

### Settings tab overhaul (final state, live preview removed)
- Added cross-section settings search with ranked matches and keyboard/click navigation, pinned/reorderable sections persisted to `main_settings_ui.json`, per-setting and armed per-section reset to defaults, hovered setting/section descriptions and blocked-reason help, grouped cards (Toggles/Sliders/Choices/Colors/Text & lists/Key binds/Other), dependency-aware disabled states, and status feedback.
- Added scope-limited presets: **Grim-safe**, **Legit**, and **Visual** via public config APIs with changed/unchanged/partial reporting; added Tools popover with snapshot save, export `.cbcfg`, import + validation, compare with current (embedded diff drawer), and open profiles folder.
- Per user request, removed the live preview card/toggle entirely from the Settings UI and deleted `MainSettingsPreview.java`; settings content now uses the full right-pane height. `MainSettingsComponent` preview fields/render/hover/click/action hooks were removed.
- Merged 128 EN/RU UI and description keys; helper tests `SettingsSearchTest`, `SettingsUiStateTest`, `SettingResetControllerTest`, `SettingsPresetsTest`, `MainSettingsTextTest` pass (23/23).

### ViewModel and swing animation revamp
- Fixed double rest-pose application for held items, gated hidden swing offsets, fixed equip-lowering visibility/application mismatch, removed phase jitter/snap, normalized strength/amplitude across legacy modes, removed spin shear/non-uniform scaling, improved rapid re-swing queueing (up to 4 arcs), sanitized non-finite inputs, and fixed mini-scaling order.
- Preserved all 34 existing swing modes and added 6 new modes: **Fluid Arc**, **Feather Flick**, **Heavy Cleave**, **Snap Slash**, **Pendulum**, **Orbit Twist**.
- Added tuning controls: `anim_curve` (Smooth/Snappy/Linear/Overshoot/Cubic), `anim_rotation_scale`, `anim_translation_scale`, `anim_follow_through`, `anim_offhand_strength`, and `anim_accent`, plus `anim_profile` presets (Custom/Balanced/Competitive/Cinematic/Minimal) that preserve saved settings and switch back to Custom on manual tuning.
- Reordered settings into logical groups with dependency-aware visibility; merged 23 EN/RU keys; `ViewModelSwingTest` 24/24 passes.

### PlayerModel shader styles and localization
- Added `shader_style` setting with **Vanilla**, **Neon Rim**, **Hologram**, **Frost**, **Ember**, and **Prism**; extended `RigPlayerLighting` UBO to 48 bytes (3 vec4s) across Java/GLSL and added shared `player_style.glsl` used by cutout/translucent/ShaderESP shaders.
- Styles work on RGBA8 and RGBA16F/HDR cutout and translucent player rig pipelines, world rendering, preview, and first-person hands; per-player UUID deterministic phase/hue offsets; world-time animation pauses with the game.
- Merged EN/RU keys (7); `PlayerModelShaderStyleTest` 9/9 plus HDR/shader/uniform tests pass.

### Localization merge
- Added and validated EN/RU strings for PlayerModel shader styles (7 keys), ViewModel controls/modes/presets (23 keys), Settings overhaul UI/descriptions (128 keys), and Inventory settings updates (3 keys including updated Vulcan label). Both language JSON files parse cleanly.

---

## 8. Local-Only Player Model Assets (Explicitly Excluded From This Push)

- Built 24 new player replacement models across six packs: cyber (`cyber_neon_runner`, `cyber_chrome_vanguard`, `cyber_arc_mech`, `cyber_phantom_spec`), adventure (`adventure_shadow_ninja`, `adventure_crimson_samurai`, `adventure_ember_dragon`, `adventure_void_explorer`), fantasy (`fantasy_emerald_knight`, `fantasy_royal_mage`, `fantasy_valkyrie`, `fantasy_obsidian_king`), apex (`apex_mech_titan`, `apex_neon_striker`, `apex_orbital_reaver`, `apex_quantum_reaper`), mythic (`mythic_celestial_seraph`, `mythic_obsidian_wyrm`, `mythic_astral_oracle`, `mythic_golden_valkyrie`), and prism (`prism_crimson_ronin`, `prism_shadow_assassin`, `prism_crystal_golem`, `prism_sky_corsair`).
- After in-game preview feedback, rebuilt the cyber/adventure/fantasy packs with 256×256 smooth material atlases, cleaned UV cells, improved geometry/wings/capes/weapons and rigid-attachment profiles; ultra-detail packs use 256×256 atlases, 256×256 icons, 6.4k–8.5k raw vertices / ~36k–48k imported vertices, and 256×256 hand-painted material tiles.
- All 27 bundled appearances (3 base + 24 new) loaded and compiled through the real Java importer/compiler in a temporary local test (0 failures), plus independent OBJ/UV/PNG/profile validation (0 errors) and visual preview review.
- **These asset files, catalogs, profiles, textures and icons, and the temporary all-catalog test are intentionally not committed or pushed.** They remain untracked in the local working tree.

---

## 9. Verification Performed (Final)

- **Test-only fixes during verification:** corrected 4 lambda-capture compile errors and 2 expectation mistakes in `ElytraFlyGrimTest`; corrected the temporary catalog test discovery (later reverted for push). No runtime regressions were introduced.
- **Subproject JUnit suites (rerun after final code):** `:client:test` (595 tests), `:features:module:test` (253), `:features:gui:test` (24), `:runtime:test`, `:render:engine:rhi:test`, `:render:engine:test`, `:render:engine:renderer:ui:test`, and `:util:test` all passed.
- **Root `:test`:** executed in 7 smaller sequential batches (features, UI runtime script/action/asset, UI runtime core/input/layout, UI runtime render/UI renderer, direct UI tests, render engine subpackages, and remaining packages) — all batches passed. This replaced the heavy combined test command after the host crash and avoids repeating it.
- **Contract/boundary gates:** `:verifyUiApiContract`, `:verifyUniformSourceBoundary`, `:verifyModuleBoundaries`, `:verifySvgMsdfToolIsolation`, `:verifyResourcePackaging`, `:verifyBundledGeckoLib`, `:verifyBundledModules`, `validateMixinStructure`, and `validateMixinSignatures` all passed.
- **Node UI compiler/contract tests:** **287/287 passing**; strict style-shape parity passed.
- **Build-logic tests:** `FastJarPackerTest` **8/8 passing**.
- **JAR packaging:** `:jar` built `build/libs/combatant-0.4.3.jar` (194,957,546 bytes including local-only models; 47 s cold-cache build).
- **Release pipeline:** all seven 0.4.3 profiles (`releaseFull` + six slim targets) built and passed post-write verification in **11 s** using FastJarPacker raw-copy: local sizes 193,989,611 (full), 78,058,130 (android-arm64), 67,294,482 (linux-arm64), 73,423,837 (linux-x86_64), 75,273,039 (macos-arm64), 77,211,601 (macos-x86_64), 68,204,652 (windows-x86_64).
- **Whitespace/hygiene:** `git diff --check` clean.

---

*End of completed-work changelog.*
