/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { numberField } = await import(new URL('stepper.js', api));

const bindingId = 9007199254740993n, editId = bindingId + 1n, sequence = editId + 1n;
function callback(editing = false, overrides = {}, event = {}) {
  return Object.freeze({ controlKey: 'number', componentId: 1, bindingId,
    sequence, revision: 3, editId: editing ? editId : 0, committed: 2, display: editing ? 3 : 2,
    editing, writable: true, ...overrides, event: Object.freeze({ type: 'keyDown',
      action: '@mounted.1.settingEdit', physicalKey: 0, shortcutKey: 0, modifiers: 0,
      repeat: false, width: 100, height: 20, ...event }) });
}
const apply = text => () => ({ type: 'apply', text });
const preview = text => () => ({ type: 'preview', text });
const operation = type => () => ({ type });

test('numeric editor parses complete tokens, not textInput fragments', () => {
  const ctx = callback(false, {}, {type: 'textInput', text: '4'});
  assert.deepEqual(numberField.focused(ctx, 'i32', current => {
    assert.equal(current, ctx);
    assert.equal(current.event.text, '4');
    return { type: 'apply', text: '124' };
  }), ['apply', bindingId, sequence, 3, 'i32', 124]);
  assert.equal(numberField.focused(ctx, 'i32', () => null), null);
  assert.equal(numberField.focused(ctx, 'i32', operation('begin')), null);
});

test('signed i64 boundaries and exact safe-integer transport', () => {
  const ctx = callback(false, {committed: 9007199254740993n, display: 9007199254740993n});
  for (const [text, expected] of [['9007199254740991', 9007199254740991],
    ['9007199254740992', 9007199254740992n], ['9223372036854775807', 9223372036854775807n],
    ['-9223372036854775808', -9223372036854775808n], ['+00000042', 42], ['-0', 0]]) {
    assert.deepEqual(numberField.focused(ctx, 'i64', apply(text)),
      ['apply', bindingId, sequence, 3, 'i64', expected]);
  }
  for (const text of ['9223372036854775808', '-9223372036854775809', '1e3', '1.0', '9'.repeat(65537)]) {
    assert.equal(numberField.focused(ctx, 'i64', apply(text)), null);
  }
  assert.equal(numberField.focused(callback(false, {committed: 9007199254740992, display: 9007199254740992}),
    'i64', apply('1')), null);
});

test('floating wire rounding and invalid complete tokens', () => {
  for (const [kind, text, value] of [['f32', '.1', Math.fround(.1)], ['f64', '-2.5e+4', -25000],
    ['i32', '-2147483648', -2147483648], ['i32', '+2147483647', 2147483647]]) {
    assert.equal(numberField.focused(callback(), kind, apply(text))[5], value);
  }
  for (const [kind, text] of [['f32', '1e39'], ['f64', '1e309'], ['i32', '2147483648'],
    ['i32', '2.5'], ['f64', 'NaN'], ['f64', 'Infinity'], ['f64', '0x10'], ['f64', ' 3'],
    ['f64', '3\n'], ['f64', '3,5'], ['f64', '-'], ['f64', '1e'], ['f64', '']]) {
    assert.equal(numberField.focused(callback(), kind, apply(text)), null);
    assert.deepEqual(numberField.focused(callback(true), kind, preview(text)),
      ['preview', bindingId, sequence, editId, kind, null]);
  }
});

test('admitted preview, explicit clear, begin, commit and cancel', () => {
  assert.deepEqual(numberField.focused(callback(), 'i32', operation('begin')), ['begin', bindingId, sequence, 3]);
  assert.deepEqual(numberField.focused(callback(true), 'f64', preview('5.5')),
    ['preview', bindingId, sequence, editId, 'f64', 5.5]);
  assert.deepEqual(numberField.focused(callback(true), 'f64', preview(null)),
    ['preview', bindingId, sequence, editId, 'f64', null]);
  for (const kind of ['commit', 'cancel']) {
    assert.deepEqual(numberField.focused(callback(true), 'i32', operation(kind)), [kind, bindingId, sequence, editId]);
    assert.equal(numberField.focused(callback(), 'i32', operation(kind)), null);
    assert.equal(numberField.focused(callback(true, {}, {repeat: true}), 'i32', operation(kind)), null);
    assert.equal(numberField.focused(callback(true, {}, {type: 'textInput', text: '1'}), 'i32', operation(kind)), null);
  }
  assert.equal(numberField.focused(callback(true), 'i32', apply('3')), null);
  assert.equal(numberField.focused(callback(), 'i32', preview('3')), null);
  assert.equal(numberField.focused(callback(true), 'i32', operation('begin')), null);
  assert.equal(numberField.focused(callback(false, {}, {repeat: true}), 'i32', operation('begin')), null);
});

test('non-admitted inputs never invoke the editor decision', () => {
  const never = () => assert.fail('editor invoked for inadmissible input');
  for (const event of [{type: 'pointerClick', button: 0}, {type: 'activate'}, {type: 'dragUpdate'},
    {action: '@mounted.1.settingEdit:increment'}, {action: 'wrong'}, {repeat: undefined},
    {type: 'textInput', text: null}]) {
    assert.equal(numberField.focused(callback(false, {}, event), 'i32', never), null);
  }
  for (const overrides of [{writable: false}, {bindingId: 0}, {sequence: 0}, {revision: -1},
    {editId: 1}, {committed: NaN}, {display: '2'}]) {
    assert.equal(numberField.focused(callback(false, overrides), 'i32', never), null);
  }
  assert.equal(numberField.focused(callback(true, {sequence: editId}), 'i32', never), null);
});

test('malformed decisions are not clear commands; wrong editor kind is rejected', () => {
  for (const decision of [undefined, [], false, {}, {type: 'preview'}, {type: 'preview', text: 3},
    {type: 'apply', text: null}, {type: 'unknown'}]) {
    assert.equal(numberField.focused(callback(true), 'i32', () => decision), null);
  }
  assert.throws(() => numberField.focused(callback(), 'boolean', apply('1')), TypeError);
  assert.throws(() => numberField.focused(callback(), 'i32', null), TypeError);
});
