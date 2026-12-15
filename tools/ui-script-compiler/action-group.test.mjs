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
const { actionGroup: A } = await import(new URL('action-group.js', api));
const { collectionActions: C } = await import(new URL('collection-actions.js', api));
const kit = new URL('kits/adobe/spectrum2/', api);
const { SpectrumButtonGroup: B } = await import(new URL('button-group.js', kit));
const { SpectrumActionGroup: G } = await import(new URL('action-group.js', kit));
const { SpectrumToggleButtonGroup: T } = await import(new URL('toggle-button-group.js', kit));

const item = (id, extra = {}) => ({ id, label: String(id), width: 100, onClick: 'act:' + id, ...extra });
const rows = A.project([item(1), item(1n), item('1')], { selectionMode: 'multiple', selectedKeys: [1n] });
assert.deepEqual(rows.map(row => row.selected), [false, true, false]);
assert(Object.isFrozen(rows) && rows.every(Object.isFrozen));
for (const mode of ['none', 'single', 'multiple']) for (const group of [{}, { disabled: true }, { readOnly: true }]) {
  for (const extra of [{}, { disabled: true }, { readOnly: true }, { onClick: undefined }]) {
    const i = item('x', extra);
    const r = A.project([i], { ...group, selectionMode: mode, selectedKeys: mode === 'none' ? [] : ['x'] })[0];
    const blocked = !!(group.disabled || group.readOnly || extra.disabled || extra.readOnly || i.onClick === undefined);
    assert.equal(r.item, i);
    assert.equal(r.blocked, blocked);
    assert.equal(r.selected, mode !== 'none');
    assert.equal(r.action, blocked ? null : i.onClick);
  }
}
for (const f of [() => A.project([item('x'), item('x')]), () => A.project([item(1.2)]),
  () => A.project([,]), () => A.project([item('x', { readOnly: 1, onClick: undefined })]),
  () => A.project([item('x', { onClick: '' })]), () => A.project([], { selectionMode: 'single', selectedKeys: ['a', 'b'] }),
  () => A.project([], { selectedKeys: ['a'] }), () => A.project([], { readOnly: null })]) assert.throws(f, TypeError);

// A group is projected directly from array indices. Its action policy must not
// depend on an overridden iterator or read the unrelated removal fields.
const indexed = [item('first'), item('second', { onClick: undefined }), item('third')];
Object.defineProperty(indexed, Symbol.iterator, { value() { throw new Error('unexpected iterator'); } });
for (const entry of indexed.slice()) {
  Object.defineProperty(entry, 'onRemove', { get() { throw new Error('unexpected removal read'); } });
}
const direct = A.project(indexed, { selectionMode: 'multiple', selectedKeys: ['second', 'offscreen'] });
assert.deepEqual(direct.map(row => row.key), ['first', 'second', 'third']);
assert.deepEqual(direct.map(row => row.selected), [false, true, false]);
assert.deepEqual(direct.map(row => row.action), ['act:first', null, 'act:third']);
assert.equal(direct[1].readOnly, true);
assert.equal(direct[1].disabled, false);
assert.equal(direct[0].item, indexed[0]);
assert.equal(Object.isFrozen(indexed[0]), false);
assert.deepEqual(Object.keys(direct[0]), ['item', 'key', 'selected', 'disabled', 'readOnly', 'blocked', 'action']);
assert.throws(() => A.project([item('valid'), , item('later')]), TypeError);
assert.throws(() => A.project([item('invalid', { onClick: null, disabled: true })]), TypeError);
// Both public families retain independent selection and blocking; ordinary
// collections must still reject missing required selection/removal actions.
const ordinary = C.project([{id:'first',onSelect:'act:first',removable:true,onRemove:'remove:first'},
  {id:'second',disabled:true,removable:true}], {selectionMode:'multiple',selectedKeys:['second']});
assert.deepEqual(ordinary.map(row=>[row.selected,row.selectionAction,row.removalAction]),
  [[false,'act:first','remove:first'],[true,null,null]]);
assert.throws(()=>C.project([{id:'missing'}], {selectionMode:'single'}),TypeError);
assert.throws(()=>C.project([{id:'missing',removable:true}]),TypeError);
assert.equal(C.project([{id:'plain',onSelect:'act'}])[0].selectionAction,null);
assert.equal(A.project([item('plain')])[0].action,'act:plain');

const entries = A.project(Array.from({ length: 25 }, (_, i) => item(String(i), { width: 44 + i * 4 })));
for (const width of [64, 85, 100, 235, 380, 441.5]) for (const gap of [0, 7, 12, 120]) {
  for (const justified of [false, true]) for (const vertical of [false, true]) {
    const q = A.fixedRows(entries, { width, height: 40, minWidth: 44, gap, rowGap: 7, vertical, justified }, i => i.width);
    assert.deepEqual(q.rows.flatMap(r => r.items.map(c => c.entry)), entries);
    let prevY = -40;
    for (const r of q.rows) {
      assert(r.y >= prevY + 40 && r.width <= width + 1e-8);
      prevY = r.y;
      let x = 0;
      for (const c of r.items) {
        assert(c.width > 0 && c.x >= x - 1e-8 && c.x + c.width <= width + 1e-8);
        x = c.x + c.width;
      }
    }
  }
}
const items = [item('a'), item('b', { disabled: true }), item('c', { onClick: undefined }), item('d', { readOnly: true })];
for (const K of [B, G, T]) for (const width of [85, 240, 480]) for (const orientation of ['horizontal', 'vertical']) {
  for (const density of ['compact', 'regular']) for (const readOnly of [false, true]) {
    const props = { key: 'g', items, width, orientation, density, justified: true, selectionMode: 'single', selectedIds: ['a'], readOnly };
    const n = K.render(props), buttons = n.children.filter(c => c.type === 'button');
    assert.equal(n.props.interactive, false);
    assert.equal(n.props.pointerEvents, 'none');
    assert.deepEqual(buttons.map(b => b.key), ['g:item:a', 'g:item:b', 'g:item:c', 'g:item:d']);
    assert.equal(buttons[0].events.click, readOnly ? undefined : 'act:a');
    assert.equal(buttons[0].props.disabled, readOnly);
    for (const b of buttons.slice(1)) {
      assert.equal(b.props.disabled, true);
      assert.equal(b.events.click, undefined);
    }
    if (K !== B) assert.equal(buttons[0].props.stateValues.selected, true);
    for (const b of buttons) {
      assert(b.style.width > 0 && b.style.left + b.style.width <= n.style.width + 1e-7);
      for (const c of b.children) assert(c.props.interactive === false && c.props.pointerEvents === 'none');
    }
    for (const c of n.children.filter(c => c.type !== 'button')) {
      assert(c.props.interactive === false && c.props.pointerEvents === 'none');
    }
  }
}
const none = T.render({ key: 'g', items, selectionMode: 'none', selectedIds: ['a'] });
assert.equal(none.children[0].props.stateValues.selected, false);
assert.throws(() => T.render({ items, selectionMode: 'single', selectedIds: ['a', 'b'] }), TypeError);
assert.throws(() => G.render({ items: [item('a'), item('a')] }), TypeError);
assert.throws(() => B.render({ items: [item(1)] }), TypeError);
console.log('Action group authoring: ' + (globalThis.__combatant_ui_validation ? 'strict' : 'release') + ' OK');
