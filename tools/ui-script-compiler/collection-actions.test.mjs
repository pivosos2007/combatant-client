/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
// Existing SpectrumFoundation reads the runtime's legacy global API.
globalThis.ui = ui;
const { collectionActions } = await import(new URL('collection-actions.js', api));
const { SpectrumTagGroup } = await import(new URL('kits/adobe/spectrum2/tag-group.js', api));
const item = (id, extra = {}) => ({ id, label: String(id), removable: true,
  onSelect: 'sel:' + id, onRemove: 'rm:' + id, ...extra });
const typed = [item(1), item(1n), item('1')];
const rows = collectionActions.project(typed, { selectionMode: 'multiple', selectedKeys: [1n, 'offscreen'] });
assert.deepEqual(rows.map(r => r.selected), [false, true, false]);
assert.ok(Object.isFrozen(rows) && rows.every(Object.isFrozen));
assert.equal(rows[1].item, typed[1]);
assert.equal(Object.isFrozen(typed[1]), false);
for (const group of [{}, { disabled: true }, { readOnly: true }]) {
  for (const extra of [{}, { disabled: true }, { readOnly: true }, { removable: false }]) {
    for (const mode of ['none', 'single', 'multiple']) {
      const source = item('x', extra);
      const row = collectionActions.project([source], { ...group, selectionMode: mode,
        selectedKeys: mode === 'none' ? [] : ['x'] })[0];
      const blocked = !!(group.disabled || group.readOnly || extra.disabled || extra.readOnly);
      assert.equal(row.item, source);
      assert.equal(row.blocked, blocked);
      assert.equal(row.selected, mode !== 'none');
      assert.equal(row.selectionAction, blocked || mode === 'none' ? null : source.onSelect);
      assert.equal(row.removalAction, blocked || extra.removable === false ? null : source.onRemove);
    }
  }
}
const bad = f => assert.throws(f, TypeError);
bad(() => collectionActions.project([item('x'), item('x')]));
bad(() => collectionActions.project([item(1.2)]));
bad(() => collectionActions.project([item(1n << 4096n)]));
bad(() => collectionActions.project([item('x', { removable: 1 })]));
bad(() => collectionActions.project([item('x', { onRemove: undefined })]));
bad(() => collectionActions.project([item('x', { onSelect: undefined })], { selectionMode: 'single' }));
bad(() => collectionActions.project([], { selectionMode: 'single', selectedKeys: ['a', 'b'] }));
bad(() => collectionActions.project([], { selectedKeys: ['a'] }));
bad(() => collectionActions.project([], { readOnly: null }));
bad(() => collectionActions.project([], { unexpected: true }));
bad(() => collectionActions.project([], { selectionMode: 'multiple', selectedKeys: ['a', 'a'] }));
bad(() => collectionActions.project(Array(1)));

function find(node, key) {
  if (node.key === key) return node;
  for (const child of node.children) {
    const match = find(child, key);
    if (match) return match;
  }
}
const items = [item('a'), item('b', { disabled: true }), item('c', { removable: false })];
for (const mode of ['none', 'single', 'multiple']) for (const readOnly of [false, true]) {
  for (const reducedMotion of [false, true]) {
    const root = SpectrumTagGroup.render({ key: 'tags', width: 430, items, selectionMode: mode,
      selectedIds: mode === 'none' ? [] : ['a'], readOnly, reducedMotion });
    const entry = find(root, 'tags:entry:a');
    const select = find(entry, 'tags:item:a'), remove = find(entry, 'tags:remove:a');
    assert.equal(entry.props.pointerEvents, 'none');
    assert.equal(entry.props.interactive, false);
    assert.equal(select.style.left + select.style.width, remove.style.left);
    assert.equal(remove.style.left + remove.style.width, entry.style.width);
    assert.equal(select.type, mode === 'none' ? 'stack' : 'button');
    assert.equal(select.events.click, mode !== 'none' && !readOnly ? 'sel:a' : undefined);
    assert.equal(remove.events.click, !readOnly ? 'rm:a' : undefined);
    assert.equal(find(root, 'tags:remove:b').events.click, undefined);
    assert.equal(find(root, 'tags:remove:b').props.disabled, true);
    assert.equal(find(root, 'tags:remove:c'), undefined);
    if (reducedMotion) assert.equal(remove.props.stateMotions.hover.durationMs, 0);
    if (mode !== 'none') {
      assert.equal(select.props.stateValues.selected, true);
      assert.equal(select.props.disabled, readOnly);
    }
  }
}
const narrow = SpectrumTagGroup.render({ key: 'tags', width: 96, maxRows: 1, items });
assert.ok(find(narrow, 'tags:overflow'));
assert.equal(find(narrow, 'tags:entry:b'), undefined);
bad(() => SpectrumTagGroup.render({ width: 96, maxRows: 1, items: [item('a'), item('a')] }));
bad(() => SpectrumTagGroup.render({ items: [item(1)] }));
const reordered = SpectrumTagGroup.render({ key: 'tags', items: [...items].reverse(), selectionMode: 'multiple', selectedIds: ['a'] });
assert.equal(find(reordered, 'tags:item:a').events.click, 'sel:a');
assert.equal(find(reordered, 'tags:remove:a').events.click, 'rm:a');
console.log('Collection actions: ' + (globalThis.__combatant_ui_validation ? 'strict' : 'release') + ' OK');
