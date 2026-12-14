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
globalThis.ui = ui;
const { SpectrumTagGroup: T } = await import(new URL('kits/adobe/spectrum2/tag-group.js', api));
function find(n, key) {
  return n.key === key ? n : n.children.map(child => find(child, key)).find(Boolean);
}
const item = { id: 'a', label: 'A', onSelect: '@mounted.select:a', onRemove: '@mounted.remove:a', removable: true };
const make = (options = {}) => T.render({ key: 't', items: [item], selectionMode: 'single', selectedIds: ['a'], ...options });
const select = n => find(n, 't:item:a'), remove = n => find(n, 't:remove:a');
const tests = [];
const bad = (name, fn) => tests.push([name, () => assert.throws(fn, TypeError)]);
tests.push(['normal actions', () => {
  const n = make();
  assert.equal(select(n).events.click, item.onSelect);
  assert.equal(remove(n).events.click, item.onRemove);
  assert.equal(select(n).props.stateValues.selected, true);
}]);
tests.push(['readOnly', () => {
  const n = make({ readOnly: true });
  for (const action of [select(n), remove(n)]) {
    assert.equal(action.props.disabled, true);
    assert.equal(action.events.click, undefined);
  }
}]);
tests.push(['no selection', () => {
  const n = make({ selectionMode: 'none', selectedIds: [] });
  assert.equal(select(n).type, 'stack');
  assert.equal(select(n).events.click, undefined);
  assert.equal(remove(n).events.click, item.onRemove);
}]);
for (const [name, get] of [['select', select], ['remove', remove]]) {
  bad(name + ' replace', () => ui.modify(get(make()), n => ({ ...n, events: { click: 'other' } })));
  bad(name + ' disabled', () => ui.modify(get(make({ readOnly: true })), n => ({ ...n, props: { ...n.props, disabled: false } })));
  bad(name + ' extra action', () => ui.modify(get(make()), n => ({ ...n, events: { ...n.events, secondaryClick: 'extra' } })));
  bad(name + ' state', () => ui.modify(get(make()), n => ({ ...n, props: { ...n.props, stateValues: { ...n.props.stateValues, selected: false } } })));
  bad(name + ' child', () => ui.modify(get(make()), n => ({ ...n, children: [ui.button({ key: 'extra', onClick: 'extra' })] })));
}
bad('entry children', () => ui.modify(find(make(), 't:entry:a'), n => ({ ...n, children: [] })));
bad('root children', () => ui.modify(make(), n => ({ ...n, children: [] })));
bad('root action', () => ui.modify(make(), n => ({ ...n, events: { click: 'other' } })));
bad('nested action mutation', () => ui.modify(make(), n => { select(n).events.click = 'other'; return n; }));
bad('passive label', () => ui.modify(make({ selectionMode: 'none', selectedIds: [] }), n => { select(n).props.interactive = true; return n; }));
tests.push(['style-only', () => {
  const n = ui.modify(select(make()), n => ({ ...n, style: { ...n.style, width: 55 } }));
  assert.equal(n.style.width, 55);
  assert.equal(n.events.click, item.onSelect);
}]);
let passed = 0;
for (const [name, fn] of tests) {
  try { fn(); passed++; } catch (error) { console.error(name, error); }
}
console.log(`tag action admission: ${passed}/${tests.length}`);
assert.equal(passed, tests.length);
