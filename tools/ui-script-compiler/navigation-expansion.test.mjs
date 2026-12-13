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
const { navigation } = await import(new URL('navigation.js', api));
const kit = new URL('kits/adobe/spectrum2/', api);
const { SpectrumTabs } = await import(new URL('tabs.js', kit));
const { SpectrumAccordion } = await import(new URL('accordion.js', kit));
const { SpectrumDisclosure } = await import(new URL('disclosure.js', kit));

let checks = 0;
function ok(condition, message) { assert(condition, message); checks++; }
function bad(fn) { assert.throws(fn, TypeError); checks++; }
function all(node) { return [node, ...node.children.flatMap(all)]; }
function find(node, key) { return all(node).find(child => child.key === key); }
function passive(node) {
  for (const child of all(node)) ok(child.props.interactive === false && child.props.pointerEvents === 'none' &&
    Object.keys(child.events).length === 0, 'passive ' + child.key);
}
const item = (id, extra = {}) => ({ id, title: String(id), label: String(id), content: 'Body',
  onClick: 'action:' + id, ...extra });
const items = [item('a', { expanded: true, progress: .4 }), item('b', { expanded: false, progress: .6 }),
  item('c', { disabled: true }), item('d', { readOnly: true }), item('e', { onClick: undefined })];

const typed = navigation.projectExpansion([item(1), item(1n, { expanded: true }), item('1')]);
ok(typed[0].key === 1 && typed[1].key === 1n && typed[2].key === '1', 'exact keys');
ok(typed[1].open && typed[1].progress === 1 && !typed[0].open, 'committed expansion');
for (const mode of ['single', 'multiple']) for (const flags of [{}, { disabled: true }, { readOnly: true }]) {
  const rows = navigation.projectExpansion(items, { mode, ...flags });
  ok(Object.isFrozen(rows) && rows.every(Object.isFrozen), 'immutable projections');
  for (const [i, row] of rows.entries()) {
    const blocked = !!(flags.disabled || flags.readOnly || items[i].disabled || items[i].readOnly || !items[i].onClick);
    ok(row.item === items[i] && row.open === (i === 0), 'model remains authoritative');
    ok(row.progress === (items[i].progress ?? Number(!!items[i].expanded)), 'independent transition sample');
    ok(row.blocked === blocked && row.action === (blocked ? null : items[i].onClick), 'action fence');
  }
}
for (const fn of [
  () => navigation.projectExpansion([item('x'), item('x')]),
  () => navigation.projectExpansion([item('x', { expanded: true }), item('y', { expanded: true })], { mode: 'single' }),
  () => navigation.projectExpansion([item('x', { expanded: null })]),
  () => navigation.projectExpansion([item('x', { expanded: 1 })]),
  () => navigation.projectExpansion([item('x', { progress: NaN })]),
  () => navigation.projectExpansion([item('x', { progress: 1.1 })]),
  () => navigation.projectExpansion([item('x', { progress: -0.1 })]),
  () => navigation.projectExpansion([item('x', { progress: '0.5' })]),
  () => navigation.projectExpansion([,]),
  () => navigation.projectExpansion([], { mode: 'none' }),
  () => navigation.projectExpansion([], { unknown: true }),
  () => navigation.projectExpansion([], { readOnly: 1 }),
]) bad(fn);

for (const width of [1, 120, 480]) for (const selected of [undefined, null, 'missing', 'a', 'c']) {
  for (const readOnly of [false, true]) for (const reducedMotion of [false, true]) {
    const root = SpectrumTabs.render({ key: 't', width, items, selected, readOnly, reducedMotion });
    const strip = find(root, 't:strip');
    ok(strip.type === 'row' && strip.props.pointerEvents === 'none', 'native row');
    ok(strip.children.length === items.length, 'all tabs retained');
    const indicator = find(root, 't:indicator');
    ok((indicator.style.width > 0) === (selected === 'a' || selected === 'c'), 'no phantom selection indicator');
    passive(indicator);
    for (const [i, node] of strip.children.entries()) {
      const blocked = !!(readOnly || items[i].disabled || items[i].readOnly || !items[i].onClick);
      ok(node.key === 't:tab:' + items[i].id && node.style.position === undefined, 'stable flow tab');
      ok(node.props.disabled === blocked && node.events.click === (blocked ? undefined : items[i].onClick), 'tab admission');
      ok(node.props.stateValues.selected === (items[i].id === selected), 'tab selection');
      if (reducedMotion) ok(node.props.stateMotions.hover.durationMs === 0, 'reduced motion');
      for (const child of node.children) passive(child);
    }
    ok(ui.modify(root, ui.styleModifier({ width: 490 })).style.width === 490, 'root style modifier');
    const reordered = SpectrumTabs.render({ key: 't', items: items.slice().reverse(), selected });
    ok(find(reordered, 't:strip').children.map(n => n.key).reverse().join(',') === strip.children.map(n => n.key).join(','), 'reorder identity');
  }
}
for (const quiet of [false, true]) for (const readOnly of [false, true]) for (const reducedMotion of [false, true]) {
  const root = SpectrumAccordion.render({ key: 'a', items, expansionMode: 'single', quiet, readOnly, reducedMotion });
  for (const [i, item] of items.entries()) {
    const key = 'a:item:' + item.id, header = find(root, key), panel = find(root, key + ':panel');
    const progress = item.progress ?? Number(!!item.expanded);
    const blocked = !!(readOnly || item.disabled || item.readOnly || !item.onClick);
    ok(header.props.disabled === blocked && header.events.click === (blocked ? undefined : item.onClick), 'header admission');
    ok(header.props.stateValues.expanded === (i === 0), 'expansion independent of progress');
    ok(panel.style.height === 76 * progress && panel.style.clip === true, 'retained sampled bounds');
    ok(!!find(header, key + ':chevron:right') && !!find(header, key + ':chevron:down') && !!find(panel, key + ':content'), 'native patch keys');
    passive(panel);
    for (const child of header.children) passive(child);
    if (reducedMotion) ok(header.props.stateMotions.hover.durationMs === 0, 'header reduced motion');
  }
  ok(!!find(root, 'a:bottom-divider') === !quiet, 'quiet appearance');
  const zero = SpectrumAccordion.render({ key: 'a', items: items.map(item => ({ ...item, progress: 0 })), quiet });
  ok(all(root).map(n => n.type + ':' + n.key).join(',') === all(zero).map(n => n.type + ':' + n.key).join(','), 'retained type/key paths');
}
let renders = 0;
const presentContent = () => { renders++; return ui.button({ key: 'independent', onClick: 'inner' }); };
for (const expanded of [false, true]) for (const readOnly of [false, true]) for (const disabled of [false, true]) {
  const previous = renders;
  const root = SpectrumDisclosure.render({ key: 'd', expanded, readOnly, disabled, onClick: 'toggle', presentContent });
  const header = find(root, 'd:trigger');
  ok(header.props.stateValues.expanded === expanded && header.props.disabled === (readOnly || disabled), 'disclosure controlled');
  ok(renders === previous + Number(expanded), 'lazy content callback');
  ok(!!find(root, 'd:panel') === expanded, 'closed content absent');
  if (expanded) ok(find(root, 'independent').events.click === 'inner' && !find(root, 'independent').props.disabled, 'independent content input');
}
for (const K of [SpectrumTabs, SpectrumAccordion]) {
  bad(() => K.render({ items: [item('x'), item('x')] }));
  bad(() => K.render({ items: [item(1)] }));
  bad(() => K.render({ items: [item('x'), , item('y')] }));
}
const guarded = SpectrumTabs.render({ key: 't', items });
bad(() => ui.modify(guarded, n => ({ ...n, children: [] })));
bad(() => ui.modify(find(guarded, 't:tab:a'), n => ({ ...n, events: { click: 'different' } })));
const d = SpectrumDisclosure.render({ key: 'd', expanded: true, onClick: 'toggle', presentContent });
bad(() => ui.modify(d, n => { find(n, 'd:panel').props.interactive = true; return n; }));
console.log('Navigation expansion authoring: ' + checks + ' checks passed (' + (globalThis.__combatant_ui_validation ? 'strict' : 'release') + ')');
