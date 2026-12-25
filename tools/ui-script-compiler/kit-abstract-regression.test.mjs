/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '../..');
const MAIN_KITS = path.join(ROOT, 'src/main/resources/assets/combatant/ui/api/kits');
const DEV_KITS = path.join(ROOT, 'src/dev/resources/assets/combatant/ui/api/kits');
const stage = stageUiOverlay('combatant-abstract-');
globalThis.__combatant_ui_contract = stage.contract;
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const all = node => [node, ...node.children.flatMap(all)];
const find = (node, key) => all(node).find(child => child.key === key);
const findIn = (nodes, key) => nodes.flatMap(all).find(child => child.key === key);

try {
  const { ui } = await import(new URL('ui.js', stage.api));
  globalThis.ui = ui;
  const abstract = await import(new URL('kits/common/abstract.js', stage.api));
  const base = await import(new URL('kits/common/base.js', stage.api));
  const {
    AbstractComponent, AbstractActionComponent, AbstractSelectionComponent,
    AbstractFieldComponent, AbstractOverlayComponent, AbstractNavigationComponent,
    AbstractSurfaceComponent, AbstractCollectionComponent, AbstractKit,
  } = abstract;
  const { GoogleMaterial3 } = await import(new URL('kits/google/material3/components.js', stage.api));
  const { renderGoogleMaterial3Gallery } = await import(new URL('kits/google/material3/gallery.js', stage.api));
  const { renderAdobeSpectrum2Gallery } = await import(new URL('kits/adobe/spectrum2/gallery.js', stage.api));
  const { SpectrumActionButton } = await import(new URL('kits/adobe/spectrum2/action-button.js', stage.api));
  const { SpectrumActionGroup } = await import(new URL('kits/adobe/spectrum2/action-group.js', stage.api));
  const { SpectrumActionBar } = await import(new URL('kits/adobe/spectrum2/action-bar.js', stage.api));
  const { SpectrumColorSwatchGroup } = await import(new URL('kits/adobe/spectrum2/color-swatch-group.js', stage.api));
  const { SpectrumButton } = await import(new URL('kits/adobe/spectrum2/button.js', stage.api));

  // Material 3 inherits every component from the shared abstract kit; it owns only tokens.
  eq(Object.getPrototypeOf(GoogleMaterial3), AbstractKit, 'Material 3 extends AbstractKit');
  eq(Object.getPrototypeOf(AbstractKit), AbstractComponent, 'AbstractKit extends AbstractComponent');
  const componentMethods = ['shape', 'cornerBox', 'text', 'label', 'surface', 'ripple', 'elevation',
    'action', 'stateLayer', 'button', 'iconButton', 'fab', 'switch', 'checkbox', 'radio',
    'chip', 'tabs', 'segmented', 'connectedButtonGroup', 'textField', 'slider', 'card',
    'listItem', 'progress', 'menu', 'tooltip', 'snackbar', 'dialog', 'select', 'searchBar',
    'navigationRail', 'badge', 'menuMetrics'];
  for (const name of componentMethods) {
    ok(typeof AbstractKit[name] === 'function', `abstract component method ${name}`);
    ok(!Object.prototype.hasOwnProperty.call(GoogleMaterial3, name),
      `Material 3 inherits ${name} instead of defining it`);
  }
  for (const [name, baseClass] of Object.entries({
    AbstractActionComponent, AbstractSelectionComponent, AbstractFieldComponent,
    AbstractOverlayComponent, AbstractNavigationComponent, AbstractSurfaceComponent,
    AbstractCollectionComponent,
  })) {
    eq(Object.getPrototypeOf(baseClass), AbstractComponent, `${name} extends AbstractComponent`);
  }
  const m3Source = fs.readFileSync(path.join(DEV_KITS, 'google/material3/components.js'), 'utf8');
  ok(/class GoogleMaterial3 extends AbstractKit/.test(m3Source), 'Material 3 source inherits AbstractKit');
  ok(!/\bui\.(?:button|panel|row|column|shape|text|scroll)\s*\(/.test(m3Source),
    'Material 3 source has no bespoke node construction');
  const spectrumDir = path.join(MAIN_KITS, 'adobe/spectrum2');
  const spectrumClasses = [];
  for (const name of fs.readdirSync(spectrumDir)) {
    if (!name.endsWith('.js')) continue;
    const source = fs.readFileSync(path.join(spectrumDir, name), 'utf8');
    for (const match of source.matchAll(/export class (\w+)([^{]*)\{/g)) {
      spectrumClasses.push(`${name}:${match[1]}`);
      ok(/extends Abstract(?:Component|Kit|ActionComponent|SelectionComponent|FieldComponent|OverlayComponent|NavigationComponent|SurfaceComponent|CollectionComponent)/.test(match[0]),
        `Spectrum class extends abstract base: ${name}:${match[1]}`);
    }
  }
  ok(spectrumClasses.length >= 60, 'Spectrum classes inherit abstract component bases');
  for (const file of ['abstract.js', 'base.js', 'family.js']) {
    ok(fs.existsSync(path.join(MAIN_KITS, 'common', file)), `common module ${file}`);
  }
  const foundationSource = fs.readFileSync(path.join(spectrumDir, 'foundation.js'), 'utf8');
  ok(foundationSource.includes("from '../../common/abstract.js'"), 'SpectrumFoundation uses shared abstract base');
  const { SpectrumFoundation } = await import(new URL('kits/adobe/spectrum2/foundation.js', stage.api));
  eq(Object.getPrototypeOf(SpectrumFoundation), AbstractKit, 'SpectrumFoundation extends AbstractKit');
  ok(!Object.prototype.hasOwnProperty.call(SpectrumFoundation, 'button'), 'Spectrum inherits abstract kit components');
  for (const own of ['shape', 'cornerBox', 'action', 'button', 'switch', 'checkbox', 'radio',
    'tabs', 'card', 'dialog', 'menu', 'tooltip', 'snackbar', 'badge']) {
    eq(Object.getPrototypeOf(SpectrumFoundation)[own], AbstractKit[own], `Spectrum inherits ${own}`);
  }

  // Shared placement helper composes with layout instead of replacing root style.
  const placed = base.placeOverlay(ui.button({ key: 'placed', style: { display: 'flex',
    flexDirection: 'row', alignItems: 'center', justifyContent: 'center', width: 80, height: 32 },
    interactive: true, children: [] }), 12, 20, 100, 40);
  eq(placed.style.position, 'absolute', 'placed node absolute');
  eq(placed.style.left, 12, 'placed node x'); eq(placed.style.top, 20, 'placed node y');
  eq(placed.style.width, 100, 'placed node width'); eq(placed.style.height, 40, 'placed node height');
  eq(placed.style.display, 'flex', 'placed node keeps display');
  eq(placed.style.alignItems, 'center', 'placed node keeps alignment');
  eq(placed.style.justifyContent, 'center', 'placed node keeps justification');

  const m3Button = findIn(renderGoogleMaterial3Gallery({}, 800, 'buttons'), 'lab:button:filled');
  eq(m3Button.style.display, 'flex', 'M3 gallery button keeps flex layout');
  eq(m3Button.style.alignItems, 'center', 'M3 gallery button keeps vertical centering');
  eq(m3Button.style.justifyContent, 'center', 'M3 gallery button keeps horizontal centering');
  eq(m3Button.style.position, 'absolute', 'M3 gallery button is placed');
  const m3Icon = findIn(renderGoogleMaterial3Gallery({}, 800, 'buttons'), 'lab:icon:0');
  eq(m3Icon.style.display, 'flex', 'M3 icon button keeps flex layout');
  eq(m3Icon.style.alignItems, 'center', 'M3 icon button centered vertically');
  eq(m3Icon.style.justifyContent, 'center', 'M3 icon button centered horizontally');

  // Action buttons participate in native flow and group placement preserves their flex root.
  const action = SpectrumActionButton.render({ key: 'act', label: 'Edit', width: 120 });
  eq(action.style.display, 'flex', 'action button is flow based');
  eq(action.style.position, undefined, 'action button is not absolute by default');
  eq(action.style.alignItems, 'center', 'action button centers content');
  const actionBar = SpectrumActionBar.render({ key: 'bar', width: 560,
    selectedItemCount: 2, items: [{ id: 'edit', label: 'Edit', onClick: 'lab:edit' }] });
  const actionButton = find(actionBar, 'bar:action:edit');
  eq(actionButton.style.display, 'flex', 'action bar action is flow based');
  eq(actionButton.style.position, undefined, 'action bar action stays in the row flow');
  eq(find(actionBar, 'bar:actions').type, 'row', 'action bar actions use native row');
  const group = SpectrumActionGroup.render({ key: 'grp', width: 360, density: 'compact',
    selectionMode: 'single', selectedIds: ['a'], items: [
      { id: 'a', label: 'List', onClick: 'lab:a' }, { id: 'b', label: 'Grid', onClick: 'lab:b' }] });
  const groupButton = find(group, 'grp:item:a');
  eq(groupButton.style.display, 'flex', 'group placement preserves flex action root');
  eq(groupButton.style.position, 'absolute', 'group places action root absolutely');
  ok(Array.isArray(groupButton.children) && groupButton.children.length > 0, 'group action children retained');

  // Swatch grid placement keeps the grid template and grid-only children.
  const swatchGroup = SpectrumColorSwatchGroup.render({ key: 'sg', width: 300,
    items: [{ id: 'a', color: '#FF112233' }, { id: 'b', color: '#FF445566', selected: true,
      onClick: 'lab:b' }] });
  ok(swatchGroup.style.gridTemplateColumns.length > 0, 'swatch group owns grid template');
  ok(swatchGroup.children.every(child => child.style.position === undefined), 'swatch cells stay in grid flow');
  const placedGroup = findIn(renderAdobeSpectrum2Gallery({ adobeSwatchSelected: '0' }, 900, 'color-swatch'), 's2:swatch:group');
  ok(placedGroup.style.gridTemplateColumns.length > 0, 'gallery placement preserves swatch grid');
  eq(placedGroup.style.position, 'absolute', 'gallery swatch group placed');
  ok(placedGroup.children.every(child => child.style.position === undefined), 'gallery swatch cells flow in grid');

  // Wide radio reference keeps separate non-overlapping column headings.
  const radioPage = renderAdobeSpectrum2Gallery({ adobeSwatchSelected: '0' }, 900, 'radio');
  const defaultHeading = findIn(radioPage, 's2g:radio-default-heading');
  const accentHeading = findIn(radioPage, 's2g:radio-accent-heading');
  ok(defaultHeading && accentHeading, 'both radio column headings present');
  ok(defaultHeading.style.left + defaultHeading.style.width <= accentHeading.style.left + 0.001,
    'radio headings do not overlap');
  ok(accentHeading.style.left + accentHeading.style.width <= 900 - 24 + 0.001,
    'radio right heading inside content bounds');

  // Semantic component keys produced by composed kit controls must satisfy the native grammar.
  const illustrated = renderAdobeSpectrum2Gallery({}, 800, 'illustrated-message');
  const illustration = findIn(illustrated, 's2:illustration:vertical');
  const keys = all(illustration).map(node => node.key);
  ok(keys.every(key => !key.startsWith('@component:') || !key.includes('::')),
    'semantic child keys have no empty field');
  const actionKey = keys.find(key => key.startsWith('@component:')
    && key.endsWith('spectrum2:button:6:action:'));
  ok(typeof actionKey === 'string' && actionKey.startsWith('@component:46:'),
    'semantic action chain is valid');
  ok(keys.includes('action:label'), 'component presentation children use local keys');

  // Material 3 uses bundled Montserrat; no dev Roboto download remains.
  eq(GoogleMaterial3.font, 'Montserrat', 'Material 3 font is Montserrat');
  const m3Gallery = fs.readFileSync(path.join(DEV_KITS, 'google/material3/gallery.js'), 'utf8');
  ok(!/Roboto/.test(m3Source) && !/Roboto/.test(m3Gallery), 'Material 3 source has no Roboto reference');
  ok(!fs.existsSync(path.join(ROOT, 'src/dev/java/combatant/client/render/engine/text/dev/GoogleMaterialFonts.java')),
    'dev Roboto font catalog removed');
  const gradle = fs.readFileSync(path.join(ROOT, 'build.gradle'), 'utf8');
  ok(!gradle.includes('prepareDevUiFonts') && !gradle.includes('roboto_regular.ttf'),
    'no dev Roboto font download task');
  const labSource = fs.readFileSync(path.join(ROOT,
    'src/dev/java/combatant/client/features/gui/clickgui/sections/dev/UiComponentLabSection.java'), 'utf8');
  ok(!labSource.includes('"Roboto"') && labSource.includes('"Montserrat"'),
    'component lab measures Material 3 with Montserrat');

  // Shared Spectrum button stays passive-decoration safe through its abstract base.
  const button = SpectrumButton.render({ key: 'b', label: 'Save', onClick: 'lab:s' });
  eq(button.key, 'b', 'Spectrum button root key');
  eq(button.events.click, 'lab:s', 'Spectrum button action');
  eq(button.style.cursor, 'pointer', 'Spectrum button cursor');

  console.log(`Kit abstract regressions: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
