# Adobe Spectrum 2 — Combatant UI kit (production)

Independent native Combatant implementation of Adobe Spectrum 2 semantics and
visual language. It is not React Spectrum/React Aria and does not copy Adobe
source, DOM or React runtime code.

## Sources and provenance

- Spectrum 2 Foundations and component docs: https://s2.spectrum.adobe.com/ and
  https://spectrum.adobe.com/web/rsp/components (Button, ActionGroup, InlineAlert,
  Table, NumberField, ComboBox, DatePicker, ColorArea, ColorSlider, ColorWheel,
  ColorField, Picker, Slider, RangeSlider, TagGroup, ListView, CardView, TreeView,
  Menu, Popover, StandardDialog, Toast, Tooltip, Calendar, Tabs, SideNavigation,
  Breadcrumbs, Disclosure, Accordion and related components).
- Design data/tokens: https://github.com/adobe/spectrum-design-data at commit
  `c4256ad9409425ff81abe80eb2ab432b52a35ded`.
- Behavior/state cross-check: https://github.com/adobe/react-spectrum at commit
  `5b5b089cd856dbf76a2b893fb75a588fb381838c`.
- License: Apache License 2.0 (Adobe docs/design data). See
  `THIRD_PARTY_LICENSES/UI_KITS_NOTICES.md`.

## Architecture

- Shared abstract base: `../common/abstract.js` owns the component
  implementation (`AbstractKit`) plus the family bases (`AbstractComponent`,
  `AbstractActionComponent`, `AbstractSelectionComponent`,
  `AbstractFieldComponent`, `AbstractOverlayComponent`,
  `AbstractNavigationComponent`, `AbstractSurfaceComponent`,
  `AbstractCollectionComponent`). `SpectrumFoundation` and the dev-only
  `GoogleMaterial3` both extend `AbstractKit`; the latter contributes only its
  palette, Montserrat typography and design dimensions and inherits every
  component implementation (it declares no unique component code).
- Shared tokens/primitives: `../common/base.js` provides the palette/theme
  scope (`kitTheme`, `kitPalette`, `kitScope`), shared typography
  (`textStyle`, `text`), `icon`, `box`, native flow helpers (`row`, `column`,
  `stack`, `panel`), placement helpers (`placeOverlay`, `overlayStyle`,
  `cellNode`) that preserve root flex/grid layout under gallery/overlay
  placement, motion tokens and alpha helpers. Shared semantic registration
  lives in `../common/family.js` (`defineKitFamily` over `kit.define`).
- `foundation.js` is a compatibility facade over the shared base: it exposes
  `SpectrumFoundation.colors/theme/withOpacity/size`, legacy coordinate helpers
  `text/rect/surface` still used by existing production screens, and cursor
  helpers that return inline native cursor values (`pointer`, `text`,
  `not-allowed`, ...), not utility classes. Every Spectrum component class
  extends one of the shared abstract family bases.
- Components use native flow/grid (`ui.row`, `ui.column`, `ui.panel`, grid
  tracks) for content layout. Absolute inline geometry remains only for leaf
  paint layers (track/thumb, color handles, caret/selection viewports), overlay
  placement and host animation targets whose keys are declared contracts.
- `components.js` exports all 64 component classes, color helpers, the
  compatibility `SpectrumFoundation` bridge and `SpectrumKit` (compiled
  semantic role family through `kit.define`: `actionButton`, `iconButton`,
  `toggleButton`, `checkbox`, `radio`, `singleChoice`, `multipleChoice`,
  `numberStepper`, `disclosure`, `tabs`, `panel`, `section`, `card`,
  `settingRow`, `detailRow`).
- Existing production consumers keep their raw-key `.render(props)` contracts
  (including `config_assignments.js`, `config_directory_setting.js`,
  `schematic/workspace.js`). Semantic entry points are additive:
  `SpectrumSemanticButton` (`button.js`) and `SpectrumSliderControl`
  (`slider.js`); the raw `.render` wrappers remain for the Java host's key
  routing.

```js
import { SpectrumButton, SpectrumCheckbox } from '../api/kits/adobe/spectrum2/components.js';

export function buildTemplate() {
  return SpectrumButton.render({ key: 'save', label: 'Save', onClick: 'settings:save' });
}
```

Semantic composition over shared roles:

```js
import { SpectrumKit } from '../api/kits/adobe/spectrum2/components.js';
import { kitTheme } from '../api/kits/common/base.js';

const roles = SpectrumKit(kitTheme);
const save = roles.actionButton({ key: 'save', label: 'Save', onClick: 'settings:save' });
```

Direct module imports (`../api/kits/adobe/spectrum2/button.js`, etc.) load only
the required dependency. `SourceSans3` (weights 400/600) is bundled in main
resources with `THIRD_PARTY_LICENSES/SourceSans3-OFL-1.1.txt`. Adobe Clean
Spectrum VF is restricted to Adobe software and is not redistributed; Source
Sans 3 is Spectrum's documented fallback in the font stack. Color values are
sRGB 8-bit RGBA; wide-gamut Display-P3/HDR is not claimed for these RGBA8
surfaces.

## Component contract

Every component is a pure presentation function receiving host-owned props:
- state: `disabled`, `readOnly`, controlled `selected`/`selectedIds`/`value`,
  `invalid`, `focused`, `open`, `progress`/`phase`;
- actions: explicit action references (`onClick`, `onClear`, `onChange`, ...);
  no component mutates state or owns timers;
- styling: optional `colors` palette overrides validated by `kitPalette`;
- accessibility/input: keyboard, IME, focus and pointer capture remain owned by
  the host `UiRuntime` and existing input contracts. Overlays (Menu, Dialog,
  StandardDialog, Popover, ContextualHelp, Tooltip, Toast, Picker, ComboBox,
  DatePicker) provide passive content geometry; the host owns portal placement,
  viewport flipping, dismissal and focus restoration.

Components produce retained `UiNode` trees. Dev-only gallery/overlay modules
(`gallery.js`, `overlays.js`) are not part of production resources; the Java
host supplies the component lab and action routing.

## R9 rewrite notes and deliberate deviations

- Local palette duplication was removed in favor of `kitPalette` over the
  shared theme; typography uses `SourceSans3` (`textStyle`) rather than legacy
  font utility classes.
- Composite layout was migrated to native flow/grid where compatible with the
  Java host's retained key/patch contract: ActionBar, ActionMenu, Card, Dialog,
  Popover, StandardDialog, Toast, ListView rows, CardView labels, Tabs labels,
  ColorSwatchGroup/Picker (native grid), plus shared presentation helpers.
  Existing key names (`s2:calendar`, `month-grid`, `s2:tabs:indicator`,
  `s2:slider`, `s2:range-slider`, `s2:field`, `s2:search`, `s2:number:quantity`,
  `s2:combo:input`, `s2:color:*`, overlay option/action keys) are preserved.
- Defect fixes: cursors passed as inline style now use native cursor values
  (previously `cursor-*` class tokens leaked into inline cursor style and
  resolved to the default cursor); Dialog action rows now stack once the
  measured button row would exceed the dialog width (3-button dialogs below
  462 px and 2-button dialogs below 382 px); ColorSwatchPicker uses a native
  grid and handles empty items without allocating rows; Popover/Toast/Dialog
  layouts no longer rely on root style fields being preserved by placement
  wrappers; ActionMenu triggers no longer rely on `display:flex` surviving a
  canvas placement override.
- R9 follow-up fixes: gallery/overlay placement now composes absolute bounds
  with existing root styles (`placeOverlay`) instead of replacing flex/grid
  layout (fixes icon centering, action-bar actions, swatch grid and swatch
  picker labels); Spectrum action buttons are native flex-row roots; radio
  column headings are bounded per column; semantic component presentation keys
  use local child keys (fixes Illustrated Message and Inline Alert runtime
  rejection by the Java semantic-key validator); host-driven Toast/Tooltip/
  Dialog/Color picker/Slider animation uses retained bounds/opacity/property
  patches instead of per-frame JS re-bakes, and continuous color/slider values
  are excluded from the cached tree signature while nodes update in place.
- Known gaps (host/platform): virtualization for large ListView/CardView/TreeView
  sources is eager; masonry/waterfall layout is fixed-height; arbitrary
  locale-specific numeric parsing/segmented date typing and remote combo
  queries remain host/authoring gaps; React Aria accessibility metadata and
  proprietary Adobe fonts/assets are not ported; visual GPU/FPS acceptance
  remains owner-only (no `runClient` in agent workflow). Color controls share
  integer HSV/alpha math in `color-utils.js`; dragging geometry is host-driven
  through existing pointer/keyboard routing without JS frame timers.

## Validation

- `node tools/ui-script-compiler/kit-base.test.mjs` (shared base/family)
- `node tools/ui-script-compiler/kit-source-audit.test.mjs` (legacy/class marker and source dependency audit)
- `node tools/ui-script-compiler/kits-gallery-smoke.test.mjs` (all Spectrum and
  Material 3 catalog pages + overlay modes, strict/release)
- Component regressions: `action-group`, `message`, `label-presentation`,
  `collection-view`, `collection-actions`, `tree-action-admission`,
  `tag-action-admission`, `navigation-expansion`, `navigation-route`,
  `anchored-select`, `spectrum-calendar`, `spectrum-*-admission`,
  `config-assignments-authoring`, `config-directory-semantic`, `table-view`,
  `range-consumers`, `range-values`, `progress`, `color-values`, `avatar`,
  `menu` tests under `tools/ui-script-compiler/`.

In-game visual and FPS validation remains with the project owner.
