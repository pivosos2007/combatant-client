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
const { colorControl } = await import(new URL('color-control.js', api));

const bindingId = 9007199254740993n, editId = bindingId + 1n;
const updateId = editId + 1n, endId = updateId + 1n;
const accepted = Object.freeze({status: 'DELIVERED', bindingId, sequence: updateId,
  acceptedThrough: updateId, result: 'PREVIEWED', editId: 0});
const red = Object.freeze({argb: 0x80ff0000 | 0, rainbow: true, supportsAlpha: true});
const opaque = Object.freeze({argb: 0xffff0000 | 0, rainbow: true, supportsAlpha: false});
const stop = (id, position, argb, rainbow = false) => Object.freeze({id, position, argb: argb | 0, rainbow});
const gradient = Object.freeze({enabled: true, angleDegrees: 30, maxStops: 8,
  supportsAlpha: true, supportsRainbow: true, stops: Object.freeze([
    stop('first', 0, 0xff000000), stop('middle', .5, red.argb, true),
    stop('last', 1, 0xffffffff)
  ])});
function callback(type, committed = red, overrides = {}, event = {}) {
  const editing = type !== 'dragBegin';
  return Object.freeze({controlKey: 'color', componentId: 1, bindingId,
    sequence: type === 'dragBegin' ? editId : type === 'dragUpdate' ? updateId : endId,
    revision: 3, editId: editing ? editId : 0, committed, display: committed,
    editing, writable: true, previousReceipt: type === 'dragEnd' ? accepted : undefined,
    ...overrides, event: Object.freeze({type, action: '@mounted.1.settingEdit', button: 0,
      x: 25, y: 75, localX: 25, localY: 75, width: 100, height: 100, ...event})});
}
const preview = (kind, wire) => ['preview', bindingId, updateId, editId, kind, wire];
const cancelled = ['cancel', bindingId, endId, editId];

test('alpha, hue and SV proposals preserve independent fields and use committed data', () => {
  const draft = {...red, argb: 0xff112233 | 0, rainbow: false};
  const update = callback('dragUpdate', red, {display: draft});
  assert.deepEqual(colorControl.drag(update, 'alpha', 0), preview('color', [0x40ff0000 | 0, true]));
  assert.deepEqual(colorControl.drag(update, 'alpha', 0, 'y'), preview('color', [0xbfff0000 | 0, true]));
  assert.deepEqual(colorControl.drag(update, 'alpha', 0, 'y', true), preview('color', [0x40ff0000 | 0, true]));
  for (const channel of ['hue', 'area']) {
    const expected = colorControl.pointerProposal(red, channel, 0, update.event);
    assert.equal(expected.argb >>> 24, 128);
    assert.deepEqual(colorControl.drag(update, channel, 0), preview('color', [expected.argb, true]));
  }
  assert.equal(red.argb, 0x80ff0000 | 0);
});

test('one native receipt fence, no final coordinate reconstruction', () => {
  assert.deepEqual(colorControl.drag(callback('dragBegin'), 'hue', 0), ['begin', bindingId, editId, 3]);
  assert.deepEqual(colorControl.drag(callback('dragEnd', red, {}, {width: 0}), 'hue', 0),
    ['commit', bindingId, endId, editId]);
  for (const previousReceipt of [undefined, {...accepted, result: 'INVALID'}, {...accepted, bindingId: 5},
    {...accepted, acceptedThrough: editId}, {...accepted, sequence: editId}]) {
    assert.deepEqual(colorControl.drag(callback('dragEnd', red, {previousReceipt}), 'hue', 0), cancelled);
  }
  for (const width of [0, NaN, Infinity, -1]) {
    assert.deepEqual(colorControl.drag(callback('dragUpdate', red, {}, {width}), 'hue', 0), preview('color', null));
  }
});

test('alpha capability and invalid orientation fail closed', () => {
  for (const [source, channel, hint, axis, reverse] of [
    [opaque, 'alpha', 0, 'x', false], [red, 'area', 0, 'y', false],
    [red, 'area', 0, 'x', true], [red, 'hue', NaN, 'x', false], [red, 'unknown', 0, 'x', false]
  ]) {
    assert.equal(colorControl.drag(callback('dragBegin', source), channel, hint, axis, reverse), null);
    assert.deepEqual(colorControl.drag(callback('dragUpdate', source), channel, hint, axis, reverse), preview('color', null));
    assert.deepEqual(colorControl.drag(callback('dragEnd', source), channel, hint, axis, reverse), cancelled);
  }
  assert.deepEqual(colorControl.drag(callback('dragEnd', red, {display: opaque}), 'alpha', 0), cancelled);
});

test('gradient stop recolor changes only one stable ID', () => {
  const draft = {...gradient, stops: [gradient.stops[0], stop('middle', .5, 0xff112233), gradient.stops[2]]};
  const update = callback('dragUpdate', gradient, {display: draft});
  assert.deepEqual(colorControl.dragStop(update, 'middle', 'alpha', 0), preview('gradient', [true, 30, [
    ['first', 0, 0xff000000 | 0, false], ['middle', .5, 0x40ff0000 | 0, true], ['last', 1, -1, false]
  ]]));
  assert.equal(gradient.stops[1].argb, red.argb);
  assert.deepEqual(colorControl.dragStop(callback('dragBegin', gradient), 'middle', 'area', 0),
    ['begin', bindingId, editId, 3]);
  assert.deepEqual(colorControl.dragStop(callback('dragEnd', gradient), 'middle', 'area', 0),
    ['commit', bindingId, endId, editId]);
});

test('gradient position preserves endpoint coverage and stable equal-position ordering', () => {
  const update = callback('dragUpdate', gradient);
  assert.deepEqual(colorControl.dragStopPosition(update, 'middle'), preview('gradient', [true, 30, [
    ['first', 0, 0xff000000 | 0, false], ['middle', .25, red.argb, true], ['last', 1, -1, false]
  ]]));
  assert.deepEqual(colorControl.dragStopPosition(update, 'first'), preview('gradient', null));
  assert.deepEqual(colorControl.dragStopPosition(update, 'last'), preview('gradient', null));
  const tied = {...gradient, stops: [gradient.stops[0], gradient.stops[1], stop('edge', .5, 0xff00ff00), gradient.stops[2]]};
  const same = colorControl.dragStopPosition(callback('dragUpdate', tied, {}, {localX: 50}), 'middle');
  assert.deepEqual(same[5][2].map(entry => entry[0]), ['first', 'middle', 'edge', 'last']);
});

test('missing stop never commits a prior preview; foreign events never issue commands', () => {
  const absent = {...gradient, stops: [gradient.stops[0], gradient.stops[2]]};
  for (const invoke of [props => colorControl.dragStop(props, 'middle', 'hue', 0),
    props => colorControl.dragStopPosition(props, 'middle')]) {
    assert.equal(invoke(callback('dragBegin', absent)), null);
    assert.deepEqual(invoke(callback('dragUpdate', gradient, {display: absent})), preview('gradient', null));
    assert.deepEqual(invoke(callback('dragEnd', gradient, {display: absent})), cancelled);
    for (const event of [{button: 1}, {action: 'unrelated'}, {action: '@mounted.settingEdit:toggle'}]) {
      assert.equal(invoke(callback('dragEnd', absent, {}, event)), null);
    }
    assert.equal(invoke(callback('dragEnd', absent, {writable: false})), null);
  }
  for (const type of ['pointerClick', 'activate', 'keyDown', 'textInput']) {
    assert.equal(colorControl.drag(callback(type), 'hue', 0), null);
  }
});
