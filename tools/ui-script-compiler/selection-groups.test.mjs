/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
// Older Spectrum skins use the loader's shared ui binding.
globalThis.ui = (await import(new URL('ui.js', api))).ui;
const kit = new URL('kits/adobe/spectrum2/', api);
const { SpectrumCheckboxGroup: C } = await import(new URL('checkbox-group.js', kit));
const { SpectrumRadioGroup: R } = await import(new URL('radio-group.js', kit));
const { SpectrumSelectBoxGroup: B } = await import(new URL('select-box-group.js', kit));
const { SpectrumSegmentedControl: S } = await import(new URL('segmented-control.js', kit));
const { choiceTracks } = await import(new URL('selection-group-presentation.js', kit));

let checks = 0;
function ok(condition, message) { assert(condition, message); checks++; }
function bad(fn) { assert.throws(fn, TypeError); checks++; }
function all(node) { return [node, ...node.children.flatMap(all)]; }
function find(node, key) { return all(node).find(child => child.key === key); }
function passive(node) {
  for (const child of all(node)) ok(child.props.interactive === false &&
    child.props.pointerEvents === 'none' && Object.keys(child.events).length === 0, 'passive ' + child.key);
}
const item = (id, extra = {}) => ({ id, label: id, onClick: 'action:' + id, ...extra });
const items = [item('a'), item('b', { disabled: true }), item('c', { readOnly: true }),
  item('d', { onClick: undefined }), item('e', { indeterminate: true }), item('f')];

for (const K of [C, R, B, S]) for (const width of [1, 90, 170, 400, 720]) {
  for (const orientation of ['horizontal', 'vertical']) for (const flags of [{}, { disabled: true }, { readOnly: true }]) {
    const props = { key: 'g', items, width, orientation, selectedId: 'a', selectedIds: ['a'], ...flags };
    const root = K.render(props), grid = find(root, 'g:choices');
    ok(root.props.interactive === false && root.props.pointerEvents === 'none', 'passive outer');
    ok(grid.props.interactive === false && grid.props.pointerEvents === 'none', 'passive grid');
    ok(grid.children.length === items.length, 'all items retained');
    ok(grid.style.gridTemplateColumns.length > 0 && grid.style.gridTemplateRows.length > 0, 'native grid');
    ok(grid.style.width > 0 && grid.style.height > 0 && grid.style.left + grid.style.width <= root.style.width + 1e-6 &&
      grid.style.top + grid.style.height <= root.style.height + 1e-6, 'bounded grid');
    const locations = new Set();
    for (const [i, child] of grid.children.entries()) {
      const blocked = !!(flags.disabled || flags.readOnly || items[i].disabled || items[i].readOnly || !items[i].onClick);
      ok(child.key === 'g:item:' + items[i].id && child.type === 'button', 'native identity');
      ok(child.style.position === undefined && !String(child.class).includes('absolute'), 'native cell only');
      ok(child.style.width === 'fill' && child.style.height === 'fill', 'fills cell');
      const cell = child.style.gridRow + ':' + child.style.gridColumn;
      ok(!locations.has(cell), 'unique grid cell'); locations.add(cell);
      ok(child.props.disabled === blocked && child.props.stateValues.disabled === blocked, 'blocked state');
      ok(child.events.click === (blocked ? undefined : items[i].onClick), 'blocked action');
      ok(child.props.stateValues.selected === (i === 0 || K === C && i === 4), 'controlled or mixed selection');
      for (const decoration of child.children) passive(decoration);
    }
    if (K === C) ok(root.style.height === C.height(props), 'checkbox shared height');
    const reordered = K.render({ ...props, items: items.slice().reverse(), width: 720,
      orientation: orientation === 'horizontal' ? 'vertical' : 'horizontal' });
    ok(find(reordered, 'g:choices').children.map(child => child.key).reverse().join(',') ===
      grid.children.map(child => child.key).join(','), 'key paths remain in one parent across reflow');
  }
}
for (const K of [C, R, B, S]) {
  const empty = K.render({ key: 'g', items: [] });
  ok(!find(empty, 'g:choices'), 'empty group');
  bad(() => K.render({ items: [item('a'), item('a')] }));
  bad(() => K.render({ items: [item(1)] }));
  bad(() => K.render({ items: [item('a'), , item('b')] }));
  bad(() => K.render({ items: null }));
}
const multiple = B.render({ key: 'b', items, selectionMode: 'multiple', selectedIds: ['a', 'f'] });
ok(find(multiple, 'b:item:a').props.stateValues.selected && find(multiple, 'b:item:f').props.stateValues.selected,
  'multiple card selection');
bad(() => B.render({ items, selectionMode: 'single', selectedIds: ['a', 'f'] }));
const none = S.render({ key: 's', items });
ok(find(none, 's:choices').children.every(child => !child.props.stateValues.selected), 'no inferred selection');
const hiddenTrack = S.render({ key: 's', items, hideTrack: true, width: 1, selectedId: 'f' });
ok(find(hiddenTrack, 's:item:f').props.stateValues.selected && !find(hiddenTrack, 's:track'), 'trackless selection');
const invalid = C.render({ key: 'c', invalid: true, items });
ok(!!find(invalid, 'c:help') && invalid.style.height === C.height({ invalid: true, items }), 'default validation text reserved');
const frame = choiceTracks(7, 400, 40, 100, true, 12, 4);
ok(frame.columns === 3 && frame.rows === 3 && frame.height === 128 && frame.cellWidth > 100, 'independent spacing');
console.log(`selection-groups: ${checks} checks (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
