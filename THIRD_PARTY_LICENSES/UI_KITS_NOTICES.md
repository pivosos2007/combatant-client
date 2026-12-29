# UI kit provenance (dev resources unless noted)

Google Material 3 / Material Web reference (dev-only kit):
- Repository: https://github.com/material-components/material-web
- Verified commit: `86a9ab8b346eb38c333f1fa81d870ef52587fc12`
- Token source: `tokens/_md-sys-color.scss` and `tokens/versions/v0_192/_md-sys-color.scss`
  (baseline dark scheme: primary `#D0BCFF`, on-primary `#381E72`,
  surface `#141218`, surface-container `#211F26`, error `#F2B8B5`).
- Copyright 2023 Google LLC, Apache License 2.0.
- `src/dev/resources/assets/combatant/ui/api/kits/google/material3/*.js` is an independent
  Combatant UiNode adaptation on the shared kit base. It does not bundle Lit, DOM, or
  upstream source files; component keys, native state layers, geometry and validation are
  authored against Combatant's existing UI contracts.

Montserrat (dev Material 3 kit typography):
- Bundled production font family `Montserrat` (weights 400/500/600/700) under
  `THIRD_PARTY_LICENSES/Montserrat-OFL-1.1.txt` (SIL Open Font License 1.1).
- Material 3 components and the dev gallery use Montserrat instead of Roboto;
  no dev-only font download or Roboto asset is required.

Adobe Spectrum 2 reference (production kit):
- Design data: https://github.com/adobe/spectrum-design-data
  verified commit `c4256ad9409425ff81abe80eb2ab432b52a35ded` (S2 tokens and component
  metadata; sRGB 8-bit adaptation for Combatant's RGBA8 targets).
- Component behavior docs: https://s2.spectrum.adobe.com/ and
  https://spectrum.adobe.com/web/rsp/components (Button, Picker, Slider, SearchField,
  ProgressBar, Meter, Badge, Avatar, Tabs, ActionGroup, InlineAlert, Table, etc.).
- React Spectrum reference: https://github.com/adobe/react-spectrum
  verified commit `5b5b089cd856dbf76a2b893fb75a588fb381838c` (behavior/state cross-check
  only; no React Aria runtime copied).
- License for the reference documentation/source: Apache License 2.0 (Adobe).
- `src/main/resources/assets/combatant/ui/api/kits/adobe/spectrum2/*.js` is an independent
  Combatant implementation over `kits/common/*`; it does not copy Adobe Clean Spectrum VF
  font data. Source Sans 3 is used as the documented font-stack fallback under
  `THIRD_PARTY_LICENSES/SourceSans3-OFL-1.1.txt`.

Cult UI reference and native Halo elements (`kits/common/cult.js`, `ui/effects/ui_halo_glow_batch.frag`):
- Docs: https://www.cult-ui.com/docs/components/halo-button,
  https://www.cult-ui.com/docs/components/halo-card, https://www.cult-ui.com/docs/components/halo-input,
  https://www.cult-ui.com/docs/components/halo-switch, https://www.cult-ui.com/docs/components/halo-segmented,
  https://www.cult-ui.com/docs/components/halo-toggle-group, https://www.cult-ui.com/docs/components/halo-badge,
  https://www.cult-ui.com/docs/components/halo-field, https://www.cult-ui.com/docs/components/halo-progress,
  https://www.cult-ui.com/docs/components/halo-tabs, https://www.cult-ui.com/docs/components/halo-notification,
  https://www.cult-ui.com/docs/components/halo-toast,
  https://www.cult-ui.com/docs/components/halo-search,
  https://www.cult-ui.com/docs/components/halo-dropzone,
  https://www.cult-ui.com/docs/components/bg-animate-button,
  https://www.cult-ui.com/docs/components/border-beam-button,
  https://www.cult-ui.com/docs/components/border-beam-card,
  https://www.cult-ui.com/docs/components/texture-button,
  https://www.cult-ui.com/docs/components/copy-button,
  https://www.cult-ui.com/docs/components/gradient-heading,
  https://www.cult-ui.com/docs/components/minimal-card,
  https://www.cult-ui.com/docs/components/texture-card,
  https://www.cult-ui.com/docs/components/metal-button,
  https://www.cult-ui.com/docs/components/cutout-card,
  https://www.cult-ui.com/docs/components/grid-beam,
  https://www.cult-ui.com/docs/components/text-animate,
  https://www.cult-ui.com/docs/components/color-picker
- Source repository: https://github.com/nolly-studio/cult-ui
  verified commit `d71b1428b811c2779d46ea41b7ef8c9f9c9991c2`; updated HaloButton/HaloCard/
  CopyButton/BorderBeamButton audit files: `halo-button.tsx`, `halo-card.tsx`,
  `copy-button.tsx`, `border-beam-button.tsx`; new files `metal-button.tsx`,
  `cutout-card.tsx`, `grid-beam.tsx`, `text-animate.tsx`, `color-picker.tsx`.
- License: MIT, Copyright (c) 2023 Jordan-Gilliam (LICENSE.md). Permission is hereby
  granted, free of charge, to any person obtaining a copy of this software and associated
  documentation files, to deal in the Software without restriction, subject to inclusion of
  this notice. THE SOFTWARE IS PROVIDED "AS IS" WITHOUT WARRANTY OF ANY KIND.
- Implemented Halo elements (sixteen): `CultHaloButton` (HaloButton), `CultHaloCard`
  (HaloCard), `CultHaloInput` (HaloInput), `CultHaloTextarea` (HaloTextarea),
  `CultHaloField` (HaloField composition), `CultHaloSearch` (HaloSearchInput),
  `CultHaloDropzone` (HaloDropzone), `CultHaloUploadRow` (native upload-row composition
  using the source file-type/tile pieces), `CultHaloSwitch` (HaloSwitch),
  `CultHaloSegmented` (HaloSegmented), `CultHaloToggleGroup` (HaloToggleGroup),
  `CultHaloBadge` (HaloBadge), `CultHaloProgress` (HaloProgress), `CultHaloTabs`
  (HaloTabs), `CultHaloNotification` (HaloNotification) and `CultHaloToast`
  (HaloToast surface). All are independent native rewrites on the shared abstract
  component bases (`AbstractActionComponent`, `AbstractSelectionComponent`,
  `AbstractFieldComponent`, `AbstractSurfaceComponent`, `AbstractNavigationComponent`,
  `AbstractOverlayComponent`, `AbstractKit`). No React, Motion, Tailwind, shadcn, Base UI,
  WebGL, Paper shaders or browser runtime code is included; palette values and geometry
  follow the source stylesheet.
- Additional native Cult controls (fourteen): `CultBgAnimateButton` (BgAnimateButton),
  `CultBorderBeamButton` (BorderBeamButton), `CultBorderBeamCard` (BorderBeamCard),
  `CultTextureButton` (TextureButton), `CultCopyButton` (CopyButton),
  `CultGradientHeading` (GradientHeading), `CultMinimalCard` (MinimalCard),
  `CultTextureCard` (TextureCard/Styled), `CultMetalButton` (MetalButton),
  `CultMetalIconButton` (MetalIconButton), `CultCutoutCard` (CutoutCard),
  `CultCompactCard` (CompactCard), `CultGridBeam` (GridBeam) and `CultTextAnimate`
  (TextAnimate). All use the same shared abstract bases and native primitives.
- Color picker (1): `CultColorPicker` (ColorPicker) ports the source trigger (16px
  round swatch, 20-character trimmed hex/HSL value, chevron), 240px panel with 160px
  saturation/value area, hue track, hex/HSL text input, preview swatch and the
  twelve preset swatches with selected check. Source `color-picker.tsx` owns open and
  draft state in React; the native version is a controlled `AbstractFieldComponent`
  whose host owns open/draft/focus state and pointer geometry through action props,
  keeps dark Cult tokens instead of the source white input/border, sizes the six-column
  presets to 28px so they fit the 216px panel content width, exposes
  `CULT_COLOR_PRESETS`, supports `#RRGGBB`/`#AARRGGBB`/HSL parsing and uses native mount
  motion with reduced-motion fallback (no React/Motion/Tailwind). The 2D area maps
  saturation/value in HSV to match its white/black gradient and keeps its handle
  centered on the pointer through the edges; the trigger hover layer covers the whole
  control and input caret/selection use the padded field content origin. `cultKit`
  exposes 31 elements.
- Shared declarative animation API: `ui/api/animate.js`/`animate.d.ts` exports
  `animate` (`tween`, `keyframes`, `spring`, `loop`, `plan`, `glyphs`) producing a
  serializable `node.props.animation` descriptor (`mount` finite tracks, `loop` infinite
  tracks, optional `id` restart key). The single native backend
  `UiDeclarativeAnimation` (hooked into `UiRuntime` commit/render/release) samples with the
  native easing, keyframe and spring drivers and publishes `runtimeOpacity`,
  `paintTranslateX`, `paintTranslateY`, `paintScale` and `phase` before layout/paint. No kit
  owns timers or animation loops. `UiLayerTransform` composes the new paint-only
  translate/scale props; `UiReactiveVisual.number` resolves generic `{prop}Reactive`
  `{base,terms}` descriptors for shader/float emphasis. Cult `phase` loops run 17,710
  6-second cycles (~29.5 h), a common multiple of the 6/5/4/5.5/1.15/5.25 s shader bands.
- HaloButton/HaloCard/CopyButton/BorderBeamButton follow-up: HaloButton adds per-character
  label/loading stagger, trailing spinner crossfade delay (480 ms), trailing disc, hover
  fill, reactive rim emphasis and accessible label/busy/state props; HaloCard becomes
  interactive with reactive emphasis, focus/hover rim emphasis and a native border-trail
  pass in `ui_halo_glow_batch.frag` (5.25 s comet, disabled by reduced motion); CopyButton
  adds press scale and aria-live/atomic/state fields; BorderBeamButton gains
  source-compatible `duration`, `colorVariant` palettes, `theme`, `staticColors`,
  `strength`, `brightness`, `saturation`, `hueRange` options and the shared phase loop.
- New native effects: `ui_grid_beam_batch.frag` implements the GridBeam track beams,
  bloom and intersection glow analytically from the 12 packed palette bands in
  `UiGridBeamPalette` (packed as vertex floats in the existing
  `POS2_LOCAL_COLOR_RECT_PARAMS7` layout); `ui_metal_fx_batch.frag` ports the Plasma shader
  and presets from `metal-fx` with a native rounded-ring mask in the existing
  `POS2_LOCAL_COLOR_RECT_PARAMS5` layout. Both are wired via `UiEffectPipelines`,
  `UiBatchDescriptors` prewarm, `UiSurfaceEffectEncoder`/`UiSurfaceEffectOperations` and
  `grid-beam`/`metal-fx` shape routes; shaders compile for OpenGL/Vulkan and analytic
  clip variants.
- `metal-fx` attribution: https://github.com/Jakubantalik/metal-fx (MIT License,
  Copyright (c) 2026 Jakub Antalik). The native GLSL Plasma palette/warp math and preset
  color tables in `ui_metal_fx_batch.frag` are adapted from `src/engine/shaders.ts` and
  `src/engine/presets.ts`; no React/WebGL runtime or npm package is bundled. Native
  deviations: MetalFx DOM reflection targets, the wandering outer halo/glow SVG overlay
  and its disableGlow toggle have no native counterpart (the ring shader still respects
  `disableGlow` as a stored option but no overlay is drawn), `theme: auto` resolves to
  dark because the native UI has no media-query preference hook, and the source ring is
  reconstructed with native SDF coverage rather than a canvas.
- Additional deviations for the new batch: HaloButton's layout-spring width animation is
  not available in native flow (spinner reveal uses the source 480 ms fallback); HaloCard
  focus-within is approximated by the native focus/hover state of the card node; CopyButton
  omits the source `blur(4px)` filter morph because the native UI has no per-node content
  blur (scale/opacity morph retained); CutoutCard uses a native media slot with a composed
  mountain-illustration fallback instead of Next Image, replaces the source three-layer CSS
  shadow with the single native soft shadow, approximates the inset label tracking without
  CSS letter-spacing, omits the content blur filter, and shares one 240 ms retained hover
  transition for image scale/action reveal; label and pin cutouts use separate 32/24 px
  concave native corner fillets around rounded strips (matching the source Corner
  placement) and the action reserves space in the footer row / bottom strip instead of
  overlaying body copy; CompactCard is a dense tile variant for pickers (164x150 default)
  with the same media slot/default composed neutral mountain art, 14 px concave corner
  fillets around an optional tag strip, selected ring/check badge and no Next Image; its
  press feedback is the overlay fill only (no root press scale, which opened subpixel seams
  around the overlapping cutout tag layers); GridBeam supports content-driven natural height
  and optional explicit height, removes the static grid-divider strokes so only moving glow
  renders over content, elongates vertical beams to read column separation on wide tables,
  and the gallery table uses uniform 1fr columns / five equal rows so track beams align
  exactly with cell borders; drops the Canvas2D particle dust and the 700 ms
  fade-out on inactive (active toggles immediately, rows/cols clamp 2..16), resolves
  `theme: auto` to dark, fades moving beams in over 0.8 s from mount and fades
  beam/intersection highlights through soft edge envelopes instead of popping at wrap
  boundaries; the external
  border-beam package's glow/dither/pulse modes, hue-shift animation and
  brightness/saturation color transforms are not ported (the options are accepted/stored
  for compatibility and strength scales native alpha); TextAnimate mounts its entrance
  animation without IntersectionObserver gating, supports a `run` key that restarts every
  glyph/root plan (wired to the gallery Replay button / `lab:cult:text:replay` action),
  implements the source `delay` seconds prop, keeps source em-relative offsets scaled from
  the configured font size, and leaves the source's unused `duration` prop as a no-op.
- Native shader update (`ui_halo_glow_batch.frag`): float emphasis now drives rim band
  opacity continuously (`mix(0.72,0.92)` translucent / `mix(0.5,0.78)` solid) for
  reactive HaloButton/HaloCard; the card variant draws a feathered 5.25 s comet along the
  rounded border when emphasis > 0 and reduced motion is off; layer opacity is multiplied
  into the fragment output. The unused external `metal-fx` glow/reflection code and
  NeumorphButton stacked/inset box-shadow remain documented native gaps.
- Native shape extensions used by the additional controls: `rounded-conic-gradient`
  lowers directly to the existing native `UiGradient.Conic` stop table (no new GPU pipeline
  or stencil) with optional `phase`/`rotationSeconds` spin and `pulseSeconds` alpha pulse;
  `rounded-stroke-angular` reuses the existing angular border-stroke batch shader. The dev
  host advances `phase` on both shapes and `halo-glow` shapes. No React CVA/Radix Slot,
  lucide-react, Next Image, motion or `border-beam` npm runtime is bundled.
- Additional deviations: BgAnimateButton's source `sunrise` preset has text classes but no
  conic background stops, so the native version uses a documented dawn stop fallback; the
  source four-stop candy plateau is represented by the same start/mid/start three-stop
  conic; BorderBeam maps `colorVariant` to native two-stop palettes while keeping native
  start/end defaults instead of the external border-beam glow/dither theme presets;
  CopyButton keeps clipboard state/action and timers in the host
  (native icon morph uses retained scale/opacity state), and the copy glyph is composed
  from native rounded strokes rather than lucide-react; MinimalCard/TextureCard expose
  media/title/description/content/footer slots without a Next image loader;
  GradientHeading uses the native per-line text gradient. NeumorphButton (reference
  https://www.cult-ui.com/docs/components/neumorph-button) is intentionally deferred:
  its visual contract requires stacked CSS box-shadows (an inset bottom lip plus an offset
  blurred drop shadow, with state-dependent thickness/color and no shadow when disabled),
  while the native UI stack currently provides only one unoffset soft shadow and has no
  inset shadow or multi-shadow box primitive. The batch therefore does not ship a fake lip
  layer or substitute spinner. HaloSelect, RollingNumber's host spring/format callback and
  the remaining legacy/WebGL/illustration/marketing blocks of the Cult UI catalog are not
  ported in this batch (MetalButton is now included through the native `metal-fx` port).
- Source geometry carried into native flow layout: button 46px outer, 26px content inset,
  20px Inter Medium; card 16px/15px radii, 2/18/26/34px padding, 24px section gap; input
  48px outer, 14px inset, 16/24px text; textarea 24px line-height rows with 14/10px insets
  and 5.5rem/116px minimum at the default four rows; switch 42x24 outer (36x20 sm), 40x22
  track (34x18 sm) with 3px inset and 14px/12px thumb; segmented/toggle pill 48px tall,
  36px items with px-16, 6px content origin and full-radius thumb; badge 22px outer pill,
  18px inner content row, 10px/10px label, 8px/6px/10px count padding and 22px tabular
  circle; progress 128px minimum width, 10px track wrapper (8px track, 6px fill),
  12/18px label/value, 8px header gap; field 14/19 label, 8px root gap, 4px content gap,
  14/21 description and 14/19 error; tabs 36px triggers, 24px underline gaps and 38px list,
  2px indicator, pill list 46px with 5px content inset and 36px indicator; notification/toast
  16px/15px card radii, 18px content inset, 32px dismiss circle, 14/19 title and 14/23 body;
  search 52px pill, 18px inset, 12px gap, 32px avatar, 16/24 text, 24px loading/clear slot
  and 14px glyph; dropzone 16px/15px chrome, 26/34px insets, 48px idle icon circle,
  14/23 label, 12/16 hint, 136px minimum body, 64px file tiles and 34px file badges;
  upload row 12px radius, 13px insets, 44px tile, 18px name, 16px metadata/percent and
  6px progress track.
- Native effect extension: `ui_halo_glow_batch.frag` is an original GPL-3.0-or-later
  fragment shader wired through `UiEffectPipelines`, `UiBatchDescriptors`,
  `UiSurfaceEffectEncoder`/`UiSurfaceEffectOperations` and the `halo-glow` shape route. It
  reproduces the blurred CSS gradient bands and radial underlays for button, card, input,
  search, switch shell/track, segmented/toggle, progress, indeterminate progress strip,
  badge rims and the live-dot opacity pulse in display sRGB inside a rounded-rectangle
  coverage SDF, plus the phase-driven quarter-arc spinner ring (variant 10) and a
  procedural swirled gradient/checks disc (variant 11) used as the native approximation of
  the HaloSearch Paper Warp AI gradient avatar. Rim variants
  (default/success/destructive) apply to badge, button, card, notification/toast and other
  rim surfaces. The switch track carries an interpolated checked mix. Backdrop blur uses
  the existing native current-target blur; gradient fills use the existing rounded-gradient
  shape.
- Depth-stack layout API: `api/depth-stack.js` (`depthStack.create`, `depthStack.itemKey`)
  emits a normal native STACK with retained depth props (`depthStack`, `depthGap`,
  `depthPeek`, `depthDurationMs`, `depthEasing`) and retained per-item `depthProgress` /
  `depthScale` signals. Each item wrapper is an explicit `layer: true` retained layer
  (`UI-LAYERS.md`) with ascending `zIndex`, a batch barrier, fixed paint-only scale floor
  `0.5` and reactive `scaleTo: 1` driven by `scaleSignal: 'depthScale'`; layer clip stays
  `none`, so full-height cards are never clipped or content-faded. `UiLayoutEngine`
  measures every child once and keeps every layer at full natural height: children are
  ordered back-to-front, collapsed deeper layers overlap behind the opaque front card
  exposing `peek` above it, and the optional `cornerRadius` guard keeps their bottoms
  above the front card's rounded bottom corners even when card heights differ. Expanding
  animates each layer's top position through retained `UiState.layoutMotion` (`depth:top`,
  200ms ease-out-cubic in the dev overlay) into a fanned `gap` column, while the retained
  `depthScale` signal blends collapsed depth scale back to `1`; add/remove/promote
  changes animate both position and scale instead of snapping. Collapsed back wrappers
  disable hidden child input until expanded; their content stays opaque and is occluded
  naturally by the front card's opaque base. Each wrapper uses retained `opacityReactive`
  `depthProgress` for whole-card enter/exit opacity (the layer opacity path uses the
  shared compositor, falling back to direct layer painting for the card's backdrop blur).
  The native `halo-glow` shape/encoder/shader carries the authored/lifecycle color alpha
  into vertex alpha (no forced opaque alpha; blob and live-dot variants multiply
  `v_Color.a`), so the Halo glow rectangle fades with its card instead of staying opaque
  during toast/notification transitions.
  Design references: Sonner `src/styles.css` stacked transform/opacity transitions
  (https://github.com/emilkowalski/sonner, accessed 2026-12-25, MIT); MDN CSS transitions
  state-to-value model
  (https://developer.mozilla.org/en-US/docs/Web/CSS/Reference/Properties/transition-behavior,
  accessed 2026-12-25). No Sonner runtime code is bundled.
- Toast stack behavior: the dev overlay `kits/cult/overlays.js` consumes ordered
  `notifications` entries from `UiComponentLabSection` and renders `CultHaloToast` cards
  through `depthStack`: bottom-right 24px margin, 360px width (viewport minus 48px), 12px
  gap, 44px collapsed peek exposing each older card's full title header above the front
  toast, and a 16px corner guard; up to four retained toasts. Collapsed older full-height
  layers paint behind the front toast at decreasing depth scale and show their titles;
  hover expands the whole stack in 200ms with timer pause and collapse, 4s auto-dismiss
  is counted down only by the fully visible front entry while collapsed (hidden older
  entries pause and keep their remaining lifetime until promoted), enter/exit is 200ms
  whole-card opacity fade, layer position and depth scale animate on add/remove/promote,
  and per-toast close control and clear-all remain. Cards carry an opaque base fill so
  overlapping layers occlude cleanly without ghosting or clipping.
  Ordering, capacity eviction, explicit dismissal and clear come from the shared ordered
  `NotificationCollector` batch API in the host adapter (the lab keeps only presentation
  enter/exit metadata); no fake per-frame geometry patches are applied to retained nodes.
  Stack cards drop the box-shadow because the overlap boundary would show a rectangular
  shadow frame around the rounded rim; the glow chrome provides depth.
- Shared field/input presentation API: `kits/common/field.js` exports `fieldTextModel`,
  `fieldFocusAction`, `fieldClearAction` and `fieldDecoration` for controlled
  focus/selection/caret/scroll/composition geometry. Cult HaloInput/HaloTextarea/
  HaloSearch, Material 3 text fields/search bar and Spectrum text/search/combo/color
  fields use this contract (including the dev `fields` snapshot); every editable gallery
  input and search routes through `kits/common/field-gallery.js` (`galleryField`,
  `galleryFieldState`) with the uniform `lab:input:focus:<id>` / `lab:input:clear:<id>`
  actions. `UiComponentLabSection` owns one shared `LabField` registry and binds all of
  them through the existing `SingleLineTextInput` + `CombatantTextInputBridge` editor
  pipeline; no per-input Java branches or JS timers.
- Documented deviations: Motion-driven spring/rAF animation, staggered per-character label
  reveals, pointer-spring width morph, spinner rotation timing variance, segmented thumb
  spring travel outside the dev host and badge press scaling are not implemented as JS
  timers or frame loops. The primary orbit, progress/indeterminate loops, live-dot pulse,
  spinner rotation, search blob motion and toast stack motion are advanced by a continuous
  host-supplied `phase`/clock sample (one unit = 6 s primary cycle; host wraps at 2530
  cycles, a common multiple of the 6/5/4/5.5/1.15 s periods) patched into retained
  props/nodes; the dev lab additionally drives switch/segmented/toggle/tab thumb bounds,
  progress fill and notification enter/exit on retained nodes. `CultBgAnimateButton`,
  beam borders, `halo-glow` surfaces, `grid-beam` and `metal-fx` rings carry shared
  `animate.loop('phase', ...)` descriptors consumed by `UiDeclarativeAnimation` (the dev
  lab no longer patches phase); reduced motion freezes those layer animations and forces
  static border/conic paints.
  Toast stack layer overlap,
  expansion and item fade are native depth-stack layout/retained motion (not dev host
  geometry patches).
  Component props expose `reducedMotion` (freezes phase, holds the indeterminate strip at
  x=0, live dot at full opacity, blob at phase zero and zeroes state motions); the dev
  gallery does not read an OS reduced-motion setting. The Warp avatar is a shader
  approximation without the Paper/WebGL shader dependency. HaloTextarea uses the shared
  single-line platform editor surface for inline typing; Enter does not insert a newline
  until a multiline native editor route is exposed. Native labels cannot receive OS
  file drops; HaloDropzone exposes host callbacks and file metadata, and its file
  thumbnails are coloured type badges rather than rendered file previews. HaloTabs trigger
  width is estimated from label length unless `item.width` is supplied, and the dev host
  aligns the animated indicator to measured bounds. Notification and Toast remain
  surfaces; the gallery overlay stack and dismiss controls are supplied by the dev host
  notification adapter and generic depth-stack layout, not a production global toaster.
  Item enter/exit targets are exposed as retained `depthProgress` state values; the first
  mount frame starts hidden and the next frame's target transition animates whole-card
  opacity in place. Deeper layers stay full height behind the opaque front card without
  clipping or content fading; explicit `layer: true` / `zIndex` isolation and a retained
  `depthScale` signal drive collapsed depth scaling and its 200ms return to `1` while
  per-layer retained layout motion (`depth:top`) translates each layer into place when
  expanding or changing rank; the 16px corner guard keeps card bottoms clear of the
  front card's rounded bottom corners, so mixed-height cards layer cleanly and the front
  never jumps or leaves the viewport. Halo glow vertices honor the card's alpha channel
  so the whole rectangle fades on both toasts and notifications. The
  live dot pulse runs through the native shader; loading uses a native phase spinner.
  CSS blur radii are evaluated by an analytic
  soft-alpha falloff in the shader rather than a separate Gaussian pass. Switch touch slop
  is limited to the visible 42x24/36x20 native bounds instead of the CSS ::after 44px hit
  extension. HaloField's source slot components are exposed as label/control/description/
  error props on one native field layout. Inter sizes, weights and line-heights follow the
  source; CSS letter-spacing and OpenType tabular-nums are not exposed by the native text
  style, so badge digit stability comes from its fixed padding/min-width/22px
  single-digit circle geometry.
