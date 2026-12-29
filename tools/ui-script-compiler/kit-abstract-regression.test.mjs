/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { stageUiOverlay } from './stage-ui-overlay.mjs';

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
  const base = await import(new URL('kits/common/base.js', stage.api));
  const { GoogleMaterial3 } = await import(new URL('kits/google/material3/components.js', stage.api));
  const { renderGoogleMaterial3Gallery } = await import(new URL('kits/google/material3/gallery.js', stage.api));
  const { renderAdobeSpectrum2Gallery } = await import(new URL('kits/adobe/spectrum2/gallery.js', stage.api));
  const { SpectrumActionButton } = await import(new URL('kits/adobe/spectrum2/action-button.js', stage.api));
  const { SpectrumActionGroup } = await import(new URL('kits/adobe/spectrum2/action-group.js', stage.api));
  const { SpectrumActionBar } = await import(new URL('kits/adobe/spectrum2/action-bar.js', stage.api));
  const { SpectrumColorSwatchGroup } = await import(new URL('kits/adobe/spectrum2/color-swatch-group.js', stage.api));
  const { SpectrumButton } = await import(new URL('kits/adobe/spectrum2/button.js', stage.api));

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

  // Shared Spectrum button stays passive-decoration safe through its abstract base.
  const button = SpectrumButton.render({ key: 'b', label: 'Save', onClick: 'lab:s' });
  eq(button.key, 'b', 'Spectrum button root key');
  eq(button.events.click, 'lab:s', 'Spectrum button action');
  eq(button.style.cursor, 'pointer', 'Spectrum button cursor');

  console.log(`Kit abstract regressions: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
} finally {
  stage.dispose();
}
