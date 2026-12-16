/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import test from 'node:test';
import { readFile } from 'node:fs/promises';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { reorder } = await import(new URL('reorder.js', api));
const { ui } = await import(new URL('ui.js', api));

const item = (id, flags = {}) => ({ id, canMoveEarlier: true, canMoveLater: true,
  onSelect: `select:${typeof id}:${id}`, onMoveEarlier: `earlier:${typeof id}:${id}`,
  onMoveLater: `later:${typeof id}:${id}`, ...flags });
const definition = mode => ({ selectionMode: mode,
  presentItem: (row, _, state) => ({ children: ui.text(`${row.id}:${state.selected}`) }),
  presentMove: props => ({ children: ui.text(props.direction) }),
});
const a = item(1, { canMoveEarlier: false });
const b = item(9007199254740993n);
const c = item('1', { disabled: true });
const render = (View, items, selectedKeys, extra = {}) => View({ key: 'root', items, selectedKeys, ...extra });

test('selection and moves own independent sibling actions and preserve row keys across reorder', () => {
  const View = reorder.define('reorder-selection', definition('multiple'));
  const first = render(View, [a, b, c], [a.id, b.id]);
  const second = render(View, [b, a, c], [a.id]);
  const [select, earlier, later] = first.children[0].children;
  assert.equal(first.children[0].key, second.children[1].key);
  assert.deepEqual(first.children[0].children.map(n => n.key), second.children[1].children.map(n => n.key));
  assert.equal(select.props.stateValues.selected, true);
  assert.equal(select.events.click, a.onSelect);
  assert.equal(select.children[0].props.pointerEvents, 'none');
  assert.equal(earlier.events.click, a.onMoveEarlier);
  assert.equal(earlier.props.disabled, true);
  assert.equal(later.events.click, a.onMoveLater);
  assert.equal(later.props.disabled, false);
  assert.equal(second.children[0].children[0].props.stateValues.selected, false);
  assert.equal(first.children[2].children[0].props.stateValues.selected, false);
  assert.ok(first.children[2].children.every(n => n.props.disabled));
});

test('virtual window preserves selection outside the window and exact key domains', () => {
  const View = reorder.virtual('selection-window', definition('multiple'));
  const selected = [a.id, b.id, c.id];
  const first = render(View, [b], selected, { readOnly: true });
  const second = render(View, [a, b], selected);
  assert.equal(first.children[0].key, second.children[1].key);
  const row = first.children[0].children[0];
  assert.equal(row.children[0].props.stateValues.selected, true);
  assert.ok(row.children.every(n => n.props.disabled));
  assert.equal(second.children[0].children[0].children[0].props.stateValues.selected, true);
  assert.deepEqual(selected, [1, 9007199254740993n, '1']);
});

test('selection validates cardinality, duplicate keys and distinct action references', () => {
  const Single = reorder.define('single-reorder', definition('single'));
  assert.throws(() => render(Single, [a], [a.id, b.id]), /at most one/);
  assert.throws(() => render(Single, [a], [a.id, a.id]), /Duplicate/);
  assert.throws(() => render(Single, [a], undefined), /array/);
  assert.throws(() => render(Single, [{ ...a, onSelect: a.onMoveEarlier }], []), /distinct/);
  assert.throws(() => render(Single, [{ ...a, onSelect: undefined }], []), /distinct/);
  assert.throws(() => render(Single, [a, a], []), /Duplicate/);
});

test('modifier cannot rewrite selection action or state', () => {
  const View = reorder.define('guard-reorder', definition('multiple'));
  assert.throws(() => render(View, [a], [], { modifiers: [node => {
    node.children[0].children[0].events.click = 'other';
    return node;
  }] }), /preserve/);
  assert.throws(() => render(View, [a], [], { modifiers: [node => {
    const select = node.children[0].children[0];
    select.props.stateValues = { ...select.props.stateValues, selected: true };
    return node;
  }] }), /preserve/);
  const result = render(View, [a], [], { modifiers: [ui.styleModifier({ padding: 2 })] });
  for (const edge of ['paddingTop', 'paddingRight', 'paddingBottom', 'paddingLeft']) {
    assert.equal(result.style[edge], 2);
  }
});

test('legacy passive rows remain passive and reject selection props', () => {
  const View = reorder.define('legacy', { presentItem: row => ui.text(String(row.id)),
    presentMove: () => ({}) });
  const result = View({ key: 'root', items: [a] });
  assert.equal(result.children[0].children[0].type, 'text');
  assert.equal(result.children[0].children[0].props.pointerEvents, 'none');
  assert.throws(() => render(View, [a], []), /requires selectable/);
});
