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
const { slider } = await import(new URL('slider.js', api));

const bindingId = 9007199254740993n;
const editId = 9007199254740994n;
const updateId = editId + 1n;
const endId = updateId + 1n;
const bounds = Object.freeze({ min: 0, max: 10 });
const accepted = Object.freeze({status: 'DELIVERED', bindingId, sequence: updateId,
  acceptedThrough: updateId, result: 'PREVIEWED', editId: 0});
function callback(type, overrides = {}, event = {}) {
  const editing = type !== 'dragBegin';
  return Object.freeze({controlKey: 'numeric', componentId: 1, bindingId,
    sequence: type === 'dragBegin' ? editId : type === 'dragUpdate' ? updateId : endId,
    revision: 3, editId: editing ? editId : 0, committed: 2, display: editing ? 5 : 2,
    editing, writable: true, previousReceipt: type === 'dragEnd' ? accepted : undefined,
    ...overrides, event: Object.freeze({type, action: '@mounted.1.settingEdit', button: 0,
      x: 25, y: 75, localX: 25, localY: 75, width: 100, height: 100, ...event})});
}

test('captured drag delegates exact phase correlation and native preview admission', () => {
  assert.deepEqual(slider.drag(callback('dragBegin'), 'f64', bounds), ['begin', bindingId, editId, 3]);
  assert.deepEqual(slider.drag(callback('dragUpdate'), 'f64', bounds), ['preview', bindingId, updateId, editId, 'f64', 2.5]);
  assert.deepEqual(slider.drag(callback('dragUpdate'), 'i32', bounds), ['preview', bindingId, updateId, editId, 'i32', 3]);
  assert.deepEqual(slider.drag(callback('dragUpdate'), 'f32', {min: 0, max: Math.fround(.1)}),
    ['preview', bindingId, updateId, editId, 'f32', Math.fround(Math.fround(.1) * .25)]);
  assert.deepEqual(slider.drag(callback('dragEnd', {}, {width: 0, localX: NaN}), 'f64', bounds),
    ['commit', bindingId, endId, editId]); // END is not sampled; Java verifies release geometry.
});

test('axis, reversal, captured outside geometry and invalid geometry', () => {
  for (const [axis, reverse, expected] of [['x', false, 2.5], ['x', true, 7.5], ['y', false, 7.5], ['y', true, 2.5]]) {
    assert.equal(slider.drag(callback('dragUpdate'), 'f64', bounds, axis, reverse)[5], expected);
  }
  for (const [localX, expected] of [[-1e300, 0], [1e300, 10], [NaN, null], [Infinity, null]]) {
    assert.equal(slider.drag(callback('dragUpdate', {}, {localX}), 'f64', bounds)[5], expected);
  }
  for (const width of [0, -1, Infinity, NaN]) {
    assert.equal(slider.drag(callback('dragUpdate', {}, {width}), 'f64', bounds)[5], null);
  }
});

test('full native ranges and subnormal float32 endpoints', () => {
  const middle = callback('dragUpdate', {}, {localX: 50});
  assert.equal(slider.drag(middle, 'f64', {min: -Number.MAX_VALUE, max: Number.MAX_VALUE})[5], 0);
  assert.equal(slider.drag(middle, 'i32', {min: -2147483648, max: 2147483647})[5], 0);
  const tiny = Math.fround(2 ** -149);
  assert.equal(slider.drag(callback('dragUpdate', {}, {localX: 100}), 'f32', {min: 0, max: tiny})[5], tiny);
});

test('withdrawn or invalid bounds never commit an older draft', () => {
  for (const [kind, invalid] of [
    ['f64', null], ['f64', {min: 1, max: 1}], ['f64', {min: 2, max: 1}],
    ['f64', {min: -Infinity, max: 1}], ['f64', {min: '0', max: 1}],
    ['i32', {min: 0, max: 2147483648}], ['i32', {min: .5, max: 10}],
    ['f32', {min: 0, max: .1}], ['f32', {min: 1, max: 1 + Number.EPSILON}],
    ['f32', {min: 0, max: Number.MAX_VALUE}],
  ]) {
    assert.equal(slider.drag(callback('dragBegin'), kind, invalid), null);
    assert.deepEqual(slider.drag(callback('dragUpdate'), kind, invalid),
      ['preview', bindingId, updateId, editId, kind, null]);
    assert.deepEqual(slider.drag(callback('dragEnd'), kind, invalid), ['cancel', bindingId, endId, editId]);
  }
});

test('failed, missing, stale or foreign receipts cannot commit', () => {
  for (const previousReceipt of [undefined, {status: 'BUSY'}, {...accepted, result: 'INVALID'},
    {...accepted, bindingId: 1}, {...accepted, sequence: editId}, {...accepted, acceptedThrough: editId},
    {...accepted, editId}]) {
    assert.deepEqual(slider.drag(callback('dragEnd', {previousReceipt}), 'f64', bounds),
      ['cancel', bindingId, endId, editId]);
  }
});

test('non-admitted events cannot issue commands, including on invalid bounds', () => {
  for (const type of ['dragBegin', 'dragUpdate', 'dragEnd']) {
    for (const limit of [bounds, null]) {
      for (const event of [{button: 1}, {action: 'unrelated'}, {action: '@mounted.settingEdit:toggle'}]) {
        assert.equal(slider.drag(callback(type, {}, event), 'f64', limit), null);
      }
      assert.equal(slider.drag(callback(type, {writable: false}), 'f64', limit), null);
      assert.equal(slider.drag(callback(type, {sequence: 0}), 'f64', limit), null);
    }
  }
  for (const type of ['pointerClick', 'activate', 'keyDown', 'textInput']) {
    assert.equal(slider.drag(callback(type), 'f64', bounds), null);
  }
  assert.throws(() => slider.drag(callback('dragBegin'), 'i64', bounds), TypeError);
  assert.throws(() => slider.drag(callback('dragBegin'), 'f64', bounds, 'z'), TypeError);
  assert.throws(() => slider.drag(callback('dragBegin'), 'f64', bounds, 'x', 1), TypeError);
});
