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
const { collection } = await import(new URL('collection.js', api));
const { control } = await import(new URL('control.js', api));
const { collectionView } = await import(new URL('collection-view.js', api));

const calls = [];
const Frame = collectionView.defineFrame('StatusFrame', {
  presentStatus(status) { calls.push(status); return ui.text({ text: status }); },
});
const Action = control.defineButton('RowAction', 'action', { present: props => ({ children: ui.text(props.label) }) });
const List = collection.virtual('status-list', 'y', item => item.id,
  item => Action({ key: 'action', onClick: item.action, label: item.id }));
const items = [{ id: 'one', action: 'open:one' }, { id: 'two', action: 'open:two' }];
const window = rows => List({ key: 'viewport', items: rows, style: { width: 120, height: 40 } });
const frame = (source, rows = [], modifiers) => Frame({ key: 'frame', source, children: window(rows), modifiers });
const ready = totalCount => ({ phase: 'ready', totalCount });
const bootstrap = frame({ phase: 'loading' });
assert.equal(bootstrap.children.length, 2);
assert.equal(bootstrap.children[0].children.length, 0);
const stableKey = bootstrap.children[0].key;
const stableStyle = bootstrap.children[0].style;
for (const [source, status] of [[ready(0), 'empty'], [{ phase: 'failed' }, 'failed'],
  [{ phase: 'unavailable' }, 'unavailable'], [{ phase: 'loading' }, 'loading'], [ready(12), null]]) {
  const before = calls.length;
  const node = frame(source);
  assert.equal(node.key, bootstrap.key);
  assert.equal(node.children[0].key, stableKey);
  assert.deepEqual(node.children[0].style, stableStyle);
  assert.equal(node.children[0].type, 'scroll');
  assert.equal(node.children.length, status === null ? 1 : 2);
  if (status === null) assert.equal(calls.length, before);
  else {
    const overlay = node.children[1];
    assert.equal(calls.at(-1), status);
    assert.equal(overlay.style.position, 'absolute');
    for (const field of ['left', 'top', 'right', 'bottom']) assert.equal(overlay.style[field], 0);
    assert.equal(overlay.props.interactive, false);
    assert.equal(overlay.props.pointerEvents, 'none');
    assert.equal(overlay.children[0].props.pointerEvents, 'none');
  }
}
const a = frame(ready(200), items);
const b = frame({ phase: 'loading' }, items.slice(1));
assert.equal(a.children[0].key, b.children[0].key);
assert.equal(a.children[0].children[1].key, b.children[0].children[0].key);
assert.equal(b.children[0].children[0].children[0].events.click, 'open:two');
assert.equal(b.children[0].children.length, 1);
assert.equal(b.children.length, 2);
assert.equal(frame(ready(1), items.slice(0, 1), [ui.styleModifier({ padding: 2 })]).style.paddingLeft, 2);
for (const state of [null, {}, { phase: 'ready' }, ready(-1), ready(0.5), ready(Infinity), ready(2 ** 53),
  { phase: 'loading', totalCount: 0 }, { phase: 'other' }]) {
  assert.throws(() => frame(state), TypeError);
}
assert.throws(() => Frame({ key: 'frame', source: ready(1), children: [] }), TypeError);
assert.throws(() => Frame({ key: 'frame', source: ready(1), children: [window([]), window([])] }), TypeError);
assert.throws(() => Frame({ key: 'frame', source: ready(1), children: ui.panel({ key: '@collection:status' }) }), TypeError);
const InteractiveStatus = collectionView.defineFrame('InteractiveStatus', {
  presentStatus: () => ui.button({ key: 'retry', onClick: 'retry' }),
});
assert.throws(() => InteractiveStatus({ key: 'frame', source: { phase: 'failed' }, children: window([]) }), TypeError);
assert.throws(() => frame({ phase: 'loading' }, [], [node => ({ ...node, children: [node.children[1], node.children[0]] })]), TypeError);
assert.throws(() => frame({ phase: 'loading' }, [], [node => ({ ...node, props: { ...node.props, interactive: true } })]), TypeError);
assert.throws(() => frame({ phase: 'loading' }, [], [node => {
  node.children[1].style.position = 'relative'; return node;
}]), TypeError);
assert.throws(() => frame({ phase: 'loading' }, items, [node => {
  node.children[0].children[0].children[0].events.click = 'other'; return node;
}]), TypeError);
console.log('collection status: authoritative source, retained window, passive overlay, admission');
