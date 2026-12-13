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
const { navigationRoute: N } = await import(new URL('navigation-route.js', api));
const { SpectrumSideNavigation: Side } = await import(new URL('kits/adobe/spectrum2/side-navigation.js', api));
const { SpectrumBreadcrumbs: Crumbs } = await import(new URL('kits/adobe/spectrum2/breadcrumbs.js', api));

let checks = 0;
function ok(condition, message) { assert(condition, message); checks++; }
function bad(fn) { assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError); checks++; }
function all(node) { return [node, ...node.children.flatMap(all)]; }
function find(node, key) { return all(node).find(child => child.key === key); }
function passive(node) {
  for (const child of all(node)) ok(child.props.interactive === false && child.props.pointerEvents === 'none' &&
    Object.keys(child.events).length === 0, 'passive ' + child.key);
}
const item = (id, extra = {}) => ({ id, label: String(id), onClick: 'action:' + id, ...extra });
const tree = [item('a', { expanded: true, disabled: true, children: [item('b')] }),
  item('c', { expanded: false, children: [item('d'), item('e', { children: [item('f')] })] }),
  { id: 'group', type: 'header', label: 'Group', children: [item('g', { readOnly: true })] }, item('h', { onClick: undefined })];
for (const flags of [{}, { disabled: true }, { readOnly: true }]) {
  const rows = N.hierarchy(tree, { selected: 'd', ...flags });
  ok(rows.map(r => r.key).join(',') === 'a,b,c,d,e,f,group,g,h', 'complete preorder');
  ok(rows.filter(r => r.visible).map(r => r.key).join(',') === 'a,b,c,group,g,h', 'visible preorder');
  ok(rows[3].selected && !rows[3].visible && rows[0].open && !rows[2].open, 'owner state independent of visibility');
  ok(rows[1].depth === 1 && rows[5].depth === 2, 'depth');
  ok(rows[1].blocked === !!(flags.disabled || flags.readOnly), 'parent lock does not cascade');
  ok(rows[0].blocked && rows[7].blocked && rows[8].blocked && rows[6].heading, 'locks/headings');
  ok(Object.isFrozen(rows) && rows.every(Object.isFrozen), 'immutable projection');
}
const exact = N.hierarchy([item(1), item(1n), item('1')], { selected: 1n });
ok(exact[1].selected && !exact[0].selected && !exact[2].selected, 'typed keys');
const cycle = item('cycle'); cycle.children = [cycle];
for (const fn of [() => N.hierarchy([cycle]), () => N.hierarchy([item('x', { children: [item('x')] })]),
  () => N.hierarchy([item('x', { children: [item(1.5)] })]), () => N.hierarchy([item('x', { children: null })]),
  () => N.hierarchy([item('x', { expanded: 1 })]), () => N.hierarchy([item('x', { type: 'header' })]),
  () => N.hierarchy([,]), () => N.hierarchy([], { extra: true }), () => N.hierarchy([], { selected: {} })]) bad(fn);
for (const width of [200, 320, 570]) for (const readOnly of [false, true]) {
  const n = Side.render({ key: 's', items: tree, width, selected: 'b', readOnly, reducedMotion: true });
  const rows = find(n, 's:rows');
  ok(rows.type === 'column' && rows.children.length === 6, 'native column');
  ok(!find(n, 's:item:d'), 'closed branch absent');
  ok(find(n, 's:item:b').props.stateValues.selected && find(n, 's:item:b').props.disabled === readOnly, 'selection');
  ok(find(n, 's:item:a').props.stateValues.expanded && find(n, 's:item:a').props.disabled, 'blocked open parent');
  ok(find(n, 's:item:g').events.click === undefined && find(n, 's:item:h').events.click === undefined, 'blocked routes');
  let total = 0;
  for (const row of rows.children) {
    ok(row.style.position === undefined && row.style.marginLeft + row.style.width <= width + 1e-8, 'flow allocation');
    total += row.style.height + (row.style.marginBottom ?? 0);
    if (row.type === 'button') {
      ok(row.props.stateMotions.hover.durationMs === 0, 'reduced motion');
      row.children.forEach(passive);
    } else passive(row);
  }
  ok(total === n.style.height, 'flow height');
  const opened = Side.render({ key: 's', items: [tree[0], { ...tree[1], expanded: true }, ...tree.slice(2)], width });
  ok(find(opened, 's:item:b').key === find(n, 's:item:b').key && !!find(opened, 's:item:d'), 'stable visible keys');
}
bad(() => Side.render({ items: [item('x', { children: [item(1)] })] }));
const deep = item('leaf'); let branch = deep;
for (let i = 0; i < 256; i++) branch = item('d' + i, { expanded: true, children: [branch] });
bad(() => N.hierarchy([branch]));
const path = ['Creative Cloud', 'Projects', 'Brand assets', 'Campaign', 'Hero images'].map((label, i) => item('p' + i, { label }));
const measure = item => Math.max(42, Math.ceil(item.label.length * 16 * .54) + 22);
function legacyHidden(items, width, force) {
  const full = items.reduce((sum, item) => sum + measure(item) + 20, 0);
  if (items.length <= 3 || (!force && full <= width)) return [];
  let keep = items.length - 1, budget = measure(items[0]) + measure(items[keep]) + 68;
  while (keep > 2 && budget + measure(items[keep - 1]) + 20 < width) { keep--; budget += measure(items[keep]) + 20; }
  return items.slice(1, keep);
}
for (const width of [160, 200, 320, 440, 570, 900]) for (const force of [false, true]) for (let count = 0; count <= path.length; count++) {
  const items = path.slice(0, count), projected = N.path(items, { width, measure, forceCollapse: force });
  const expected = legacyHidden(items, width, force);
  ok(projected.hidden.map(cell => cell.entry.key).join(',') === expected.map(item => item.id).join(','), 'legacy overflow partition');
  ok(projected.visible.filter(c => c.kind === 'route').length + projected.hidden.length === count, 'lossless partition');
  ok(projected.visible.reduce((sum, c) => sum + c.width, 0) + projected.separatorWidth * Math.max(0, projected.visible.length - 1) <= width + 1e-8, 'bounded');
  ok(projected.visible.every(c => c.width > 0) && Object.isFrozen(projected.visible), 'positive immutable cells');
  for (const hasAction of [false, true]) {
    const n = Crumbs.render({ key: 'c', items, width, collapse: force, onOverflow: hasAction ? 'overflow' : undefined });
    const row = find(n, 'c:path');
    ok(row.type === 'row' && row.children.reduce((sum, c) => sum + c.style.width, 0) <= width + 1e-8, 'native bounded row');
    ok(!!find(n, 'c:overflow') === (hasAction && expected.length > 0), 'overflow admission');
    if (count) {
      const current = find(n, 'c:' + items[count - 1].id); passive(current);
      ok(current.type !== 'button', 'current is not an action');
      ok(row.children.filter(c => c.type === 'button').length === (hasAction ? count - expected.length - 1 + Number(expected.length > 0) : count - 1), 'no inaccessible hidden routes');
    }
    for (const child of row.children) ok(child.style.position === undefined, 'flow allocation');
  }
}
for (const badPath of [[item('x'), item('x')], [item('x'), , item('z')]]) bad(() => N.path(badPath, { width: 200, measure }));
bad(() => N.path(path, { width: 0, measure }));
bad(() => N.path(path, { width: 200, measure: () => NaN }));
bad(() => Crumbs.render({ items: [item('overflow')], onOverflow: 'overflow' }));
const blocked = Crumbs.render({ key: 'c', items: path, width: 160, collapse: true, onOverflow: 'overflow', readOnly: true });
ok(all(blocked).filter(c => c.type === 'button').every(c => c.props.disabled && c.events.click === undefined), 'read-only path');
const guarded = Crumbs.render({ key: 'c', items: path });
bad(() => ui.modify(guarded, n => ({ ...n, children: [] })));
bad(() => ui.modify(find(guarded, 'c:p0'), n => ({ ...n, events: { click: 'different' } })));
console.log('Navigation route assertions:', checks);
