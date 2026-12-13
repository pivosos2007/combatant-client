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
const { ui } = await import(new URL('ui.js', api));
globalThis.ui = ui;
const { collectionView: V } = await import(new URL('collection-view.js', api));
const { SpectrumListView: L } = await import(new URL('kits/adobe/spectrum2/list-view.js', api));
const { SpectrumCardView: C } = await import(new URL('kits/adobe/spectrum2/card-view.js', api));
const { SpectrumTreeView: T } = await import(new URL('kits/adobe/spectrum2/tree-view.js', api));

let checks = 0;
function ok(condition, message) { assert(condition, message); checks++; }
function bad(fn) { assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError); checks++; }
function all(node) { return [node, ...node.children.flatMap(all)]; }
function find(node, key) { return all(node).find(child => child.key === key); }
function passive(node) {
  for (const child of all(node)) ok(child.props.interactive === false && child.props.pointerEvents === 'none' &&
    Object.keys(child.events).length === 0, 'passive ' + child.key);
}
const item = (id, extra = {}) => ({ id, label: String(id), onClick: 'select:' + id, ...extra });
const tree = [item('a', { expanded: false, onToggle: 'toggle:a', children: [item('b', { children: [item('c')], onClick: undefined, onToggle: 'toggle:b' })] }),
  item('d', { expanded: true, disabled: true, children: [item('e', { readOnly: true })], onToggle: 'toggle:d' }),
  item('f', { children: [item('g')], onToggle: undefined })];
for (const flags of [{}, { disabled: true }, { readOnly: true }]) {
  const rows = V.tree(tree, { expandedKeys: ['a', 'd'], selected: 'c', ...flags });
  const blocked = !!(flags.disabled || flags.readOnly);
  ok(rows.map(r => r.key).join(',') === 'a,b,c,d,e,f,g', 'complete preorder');
  ok(rows.filter(r => r.visible).map(r => r.key).join(',') === 'a,b,d,e,f', 'external expansion snapshot');
  ok(rows[2].selected && !rows[2].visible && rows[0].open && !rows[1].open, 'hidden selection');
  ok(rows[0].selectAction === (blocked ? null : 'select:a') && rows[0].toggleAction === (blocked ? null : 'toggle:a'), 'independent actions');
  ok(rows[1].selectBlocked && rows[1].selectAction === null && rows[1].toggleBlocked === blocked, 'select absent, expansion independent');
  ok(rows[5].toggleBlocked && rows[5].selectBlocked === blocked, 'toggle absent, selection independent');
  ok(rows[3].selectBlocked && rows[3].toggleBlocked && rows[4].selectBlocked, 'disabled/readOnly');
  ok(rows[2].selectBlocked === blocked && rows[2].toggleBlocked, 'closed leaf policy and parent lock does not cascade');
  ok(Object.isFrozen(rows) && rows.every(Object.isFrozen), 'immutable projection');
  ok(rows[2].depth === 2 && rows[2].item === tree[0].children[0].children[0], 'original item identity');
}
const exact = V.tree([item(1), item(1n), item('1')], { selected: 1n, expandedKeys: [1] });
ok(exact[1].selected && !exact[0].selected && !exact[2].selected && !exact[0].open, 'exact keys/leaf cannot expand');
const custom = V.tree(tree, { selectAction: (_item, key) => 'custom:' + key, toggleAction: () => undefined });
ok(custom[1].selectAction === 'custom:b' && custom[0].toggleBlocked, 'caller-provided refs');
const cycle = item('cycle'); cycle.children = [cycle];
for (const fn of [() => V.tree([cycle]), () => V.tree([item('x', { children: [item('x')] })]),
  () => V.tree([item('x', { children: [item(1.5)] })]), () => V.tree([item('x', { children: null })]),
  () => V.tree([item('x', { children: [item('y', { onToggle: 1, children: [item('z')] })] })]),
  () => V.tree([,]), () => V.tree([], { extra: true }), () => V.tree([], { selected: {} }),
  () => V.tree([], { expandedKeys: ['x', 'x'] }), () => V.tree([], { expandedKeys: null }),
  () => V.tree([], { selectAction: 1 }), () => V.tree([{ id: 'h', type: 'header' }])]) bad(fn);
let deep = item('leaf'); for (let i = 0; i < 256; i++) deep = item('d' + i, { children: [deep] });
bad(() => V.tree([deep]));
const items = [item('a', { description: 'description', icon: 'folder', format: '.png' }), item('b', { disabled: true }),
  item('c', { readOnly: true }), item('d', { onClick: undefined }), item('e')];
for (const K of [L, C]) for (const width of [168, 360, 720]) for (const density of ['compact', 'regular', 'spacious'])
  for (const mode of ['none', 'single', 'multiple']) for (const readOnly of [false, true]) {
    const props = { key: 'v', width, density, selectionMode: mode, selectedIds: ['a'], items, readOnly,
      selectionStyle: 'checkbox', reducedMotion: true, marqueeOnHover: true };
    const n = K.render(props), group = find(n, 'v:' + (K === L ? 'rows' : 'grid'));
    ok(group.type === (K === L ? 'column' : 'panel') && group.props.interactive === false, 'native placement');
    const buttons = all(group).filter(node => node.type === 'button');
    ok(buttons.length === items.length, 'all items');
    const locations = new Set();
    for (const [i, node] of buttons.entries()) {
      const blocked = !!(mode === 'none' || readOnly || items[i].disabled || items[i].readOnly || !items[i].onClick);
      ok(node.key === 'v:' + (K === L ? 'item:' : 'card:') + items[i].id, 'raw key');
      ok(node.style.position === undefined && node.props.disabled === blocked, 'native flow and fence');
      ok(node.events.click === (blocked ? undefined : items[i].onClick), 'action');
      ok(node.props.stateValues.selected === (mode !== 'none' && i === 0), 'selection');
      ok(node.props.stateMotions.hover.durationMs === 0, 'reduced motion');
      node.children.forEach(passive);
      if (K === C) {
        const cell = node.style.gridRow + ':' + node.style.gridColumn;
        ok(!locations.has(cell) && node.style.width === 'fill' && node.style.height === 'fill', 'unique grid cell');
        locations.add(cell);
      }
    }
    if (K === L) ok(group.children.every(row => row.style.position === undefined) && group.children.reduce((sum, row) => sum + row.style.height, 0) === group.style.height, 'flow height');
    const reordered = K.render({ ...props, width: 900, items: items.slice().reverse() });
    ok(all(reordered).filter(node => node.type === 'button').map(node => node.key).reverse().join(',') === buttons.map(node => node.key).join(','), 'reflow identity');
  }
for (const K of [L, C]) {
  bad(() => K.render({ items: [item('a'), item('a')] }));
  bad(() => K.render({ items: [item(1)] }));
  bad(() => K.render({ items: [item('a:b')] }));
  bad(() => K.render({ items, selectionMode: 'single', selectedIds: ['a', 'e'] }));
  ok(all(K.render({ items: [] })).every(node => node.type !== 'button'), 'empty');
}
for (const expanded of [[], ['a'], ['a', 'b', 'd', 'f']]) for (const width of [180, 450]) for (const readOnly of [false, true]) {
  const n = T.render({ key: 't', items: tree, expanded, selected: 'c', width, readOnly, reducedMotion: true });
  const column = find(n, 't:rows'), rows = T.visibleRows(tree, expanded);
  ok(column.type === 'column' && column.children.length === rows.length && n.style.height === rows.length * 40, 'visible flow');
  ok(T.visibleRows(tree, new Set(expanded)).map(row => row.item.id).join(',') === rows.map(row => row.item.id).join(','), 'legacy Set helper');
  for (const [i, row] of column.children.entries()) {
    const { item: data, level } = rows[i], k = 't:item:' + data.id, primary = find(row, k), toggle = find(row, k + ':toggle');
    const blocked = !!(readOnly || data.disabled || data.readOnly);
    ok(row.style.position === undefined && row.props.pointerEvents === 'none', 'row flow');
    ok(primary.props.disabled === blocked && primary.events.click === (blocked ? undefined : data.onClick ?? 'lab:adobe:tree:select:' + data.id), 'primary ref');
    ok(primary.props.stateValues.selected === (data.id === 'c'), 'tree selection');
    ok(primary.style.left + primary.style.width === width, 'bounded primary');
    if (toggle) {
      ok(toggle.style.left + toggle.style.width === primary.style.left && toggle.style.height === primary.style.height, 'disjoint sibling hit regions');
      ok(toggle.props.disabled === blocked && toggle.events.click === (blocked ? undefined : data.onToggle ?? 'lab:adobe:tree:toggle:' + data.id), 'toggle ref');
      ok(toggle.props.stateValues.expanded === expanded.includes(data.id), 'controlled expansion');
      toggle.children.forEach(passive);
    }
    ok(!!toggle === !!data.children?.length && primary.style.left >= Math.min(width - 105, level * 24), 'bounded indentation');
    primary.children.forEach(passive);
    passive(find(row, k + ':selection'));
  }
}
bad(() => T.render({ items: [item('a', { children: [item('a')] })] }));
bad(() => T.render({ items: [item('a', { children: [item('a:toggle')] })] }));
const guarded = T.render({ key: 't', items: tree, expanded: ['a'] });
bad(() => ui.modify(find(guarded, 't:item:a'), node => ({ ...node, events: { click: 'different' } })));
bad(() => ui.modify(guarded, node => ({ ...node, children: [] })));
console.log(`collection-view: ${checks} checks`);
