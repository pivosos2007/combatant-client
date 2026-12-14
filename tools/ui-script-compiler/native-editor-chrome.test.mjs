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
const { textField } = await import(new URL('text-field.js', api));
const { ui } = await import(new URL('ui.js', api));

const generation = 9007199254740993n;
const active = Object.freeze({ available: true, editing: true, generation,
  textRevision: generation + 1n, shapeRevision: generation + 2n,
  compositionRevision: generation + 3n, sourceRevision: 0,
  anchor: 4, caret: 2, composing: true, dirty: true,
  canUndo: true, canRedo: false, leadingAffinity: false });

test('retirement, absent, active and terminal snapshots stay distinct', () => {
  assert.equal(textField.readEditorState(null), null);
  assert.deepEqual(textField.readEditorState({available: false, editing: false}),
    {available: false, editing: false});
  const view = textField.readEditorState(active);
  assert.deepEqual(view, active);
  assert.notEqual(view, active);
  assert.ok(Object.isFrozen(view));
  assert.deepEqual(textField.readEditorState({available: true, editing: false, generation, result: 'COMMITTED'}),
    {available: true, editing: false, generation, result: 'COMMITTED'});
});

test('native metadata projection reads only declared fields, including absent fields', () => {
  const reads = new Set();
  const source = new Proxy({...active, get text() { throw Error('draft read'); },
    get clipboard() { throw Error('clipboard read'); }, get preedit() { throw Error('preedit read'); }}, {
    get(target, key, receiver) { reads.add(key); return Reflect.get(target, key, receiver); },
  });
  assert.deepEqual(textField.readEditorState(source), active);
  assert.ok(reads.has('result'));
  assert.ok(reads.has('sourceRevision'));
  for (const key of ['text', 'clipboard', 'preedit']) assert.ok(!reads.has(key));
  const terminal = textField.readEditorState({available: true, editing: false, generation});
  for (const key of ['anchor', 'caret', 'textRevision', 'composing', 'canUndo']) assert.ok(!Object.hasOwn(terminal, key));
});

test('malformed, nonexact and stale active fields are rejected', () => {
  for (const value of [undefined, [], {}, {available: false, editing: true},
    {available: false, editing: false, generation}, {available: true, editing: false, generation, anchor: 0},
    {...active, generation: 9007199254740992}, {...active, generation: 1n << 63n},
    {...active, shapeRevision: 0}, {...active, sourceRevision: -1}, {...active, anchor: -1},
    {...active, caret: 16385}, {...active, caret: 0.5}, {...active, composing: 1},
    {...active, result: 'UNRECOGNIZED'}]) assert.throws(() => textField.readEditorState(value), TypeError);
  assert.equal(textField.readEditorState({...active, anchor: 16384}).anchor, 16384);
});

test('native chrome has one retained focus owner without draft props', () => {
  const snapshots = [];
  const Native = textField.defineNative('NativeEditorChrome', {present(props) {
    snapshots.push(props.editor);
    assert.ok(!Object.hasOwn(props, 'value'));
    assert.ok(!Object.hasOwn(props, 'text'));
    return {children: ui.text({key: 'native-paint-target'}, '')};
  }});
  const props = {key: 'editor', onFocus: 'open-editor'};
  const absent = Native({...props, editor: {available: false, editing: false}});
  const editing = Native({...props, editor: active});
  const terminal = Native({...props, editor: {available: true, editing: false, generation, result: 'CANCELLED'}});
  const retired = Native({...props, editor: null, readOnly: true});
  for (const node of [absent, editing, terminal, retired]) {
    assert.equal(node.key, absent.key);
    assert.equal(node.events.click, 'open-editor');
    assert.equal(node.children[0].props.pointerEvents, 'none');
    assert.equal(node.children[0].props.interactive, false);
  }
  assert.equal(absent.props.disabled, false);
  assert.equal(editing.props.disabled, false);
  assert.equal(retired.props.disabled, true);
  assert.deepEqual(snapshots[1], active);
  assert.equal(snapshots[3], null);
  assert.throws(() => Native({...props, editor: active, text: 'secret'}), TypeError);
  assert.throws(() => Native({...props, editor: active, value: 'secret'}), TypeError);
  assert.throws(() => Native({...props, editor: active, onClick: 'other'}), TypeError);
  assert.throws(() => Native({...props, editor: active, modifiers: [node => ({...node,
    events: {...node.events, click: 'other'}})]}), TypeError);
});

test('existing controlled text field retains its value and draft contract', () => {
  const Field = textField.define('LegacyTextFixture', {present(props) {
    assert.equal(props.value, 'accepted');
    assert.equal(props.text, 'draft');
    return {};
  }});
  const node = Field({key: 'field', value: 'accepted', text: 'draft', onFocus: 'open-editor'});
  assert.equal(node.events.click, 'open-editor');
  assert.throws(() => Field({key: 'field', value: 'accepted', onFocus: 'open-editor'}), TypeError);
});
