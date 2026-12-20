/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { materials } from '../../src/main/resources/assets/combatant/ui/api/materials.js';
import { renderTracked } from '../../src/main/resources/assets/combatant/ui/api/dependency_tracking.js';

const metadata = {
  id: 'test:material/typed',
  parameters: [
    { name: 'mode', unit: 'VALUE', kind: 'int', defaultValue: -2, range: [-2, 3] },
    { name: 'axis', unit: 'SCALAR', kind: 'vec3', defaultValue: [0, 0.5, 1], range: [0, 1] },
    { name: 'offset', unit: 'LOGICAL_PX', kind: 'vec2', defaultValue: [-1, 0.25], range: [-4, 4] },
    { name: 'bounds', unit: 'SCALAR', kind: 'vec4', defaultValue: [0, 0.25, 0.5, 1], range: [0, 1] },
    { name: 'tint', unit: 'ARGB', kind: 'argb', defaultValue: -1, range: null },
    { name: 'enabled', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null },
    { name: 'strength', unit: 'FRACTION', kind: 'float', defaultValue: 0.5, range: [0, 1] },
  ],
  defaultInputs: { lighting: 'NONE', explicitBackdrop: false, materialTexture: false },
};
const clone = () => structuredClone(metadata);
const frozenEntries = (values) => {
  for (const value of values) {
    if (value === null || typeof value !== 'object') continue;
    assert.equal(Object.isFrozen(value), true);
    if (Array.isArray(value)) {
      for (const entry of value) if (entry !== null && typeof entry === 'object') assert.equal(Object.isFrozen(entry), true);
    }
  }
};
const family = materials.define(metadata);
assert.equal(Object.isFrozen(family.metadata.parameters), true);
frozenEntries(family.metadata.parameters);
frozenEntries(family.metadata.parameters.map(parameter => parameter.defaultValue));
frozenEntries(family.metadata.parameters.map(parameter => parameter.range));
metadata.parameters[1].defaultValue[0] = 9;
metadata.parameters[1].range[1] = 9;
metadata.parameters[0].range[0] = -9;
assert.deepEqual(family.metadata.parameters[0].range, [-2, 3]);
assert.deepEqual(family.metadata.parameters[1].defaultValue, [0, 0.5, 1]);
assert.deepEqual(family.metadata.parameters[1].range, [0, 1]);
assert.throws(() => { family.metadata.parameters[1].defaultValue[1] = 2; }, TypeError);
assert.throws(() => { family.metadata.parameters[1].range[0] = -1; }, TypeError);
assert.throws(() => { family.metadata.parameters[1].defaultValue = [0, 0, 0]; }, TypeError);
assert.throws(() => { family.metadata.parameters.pop(); }, TypeError);
metadata.parameters[1].defaultValue[0] = 0;
metadata.parameters[1].range[1] = 1;
metadata.parameters[0].range[0] = -2;

assert.equal(family.overrides(), family.overrides({}));
const resolved = family.overrides({
  mode: -2, axis: [0, 0.5, 1], offset: [-4, 4], bounds: [0, 1, 1, 0],
  tint: '#80123456', enabled: false, strength: 0.25,
});
assert.deepEqual(resolved, {
  mode: -2, axis: [0, 0.5, 1], offset: [-4, 4], bounds: [0, 1, 1, 0],
  tint: 0x80123456 | 0, enabled: false, strength: 0.25,
});
assert.equal(Object.isFrozen(resolved), true);
for (const key of ['axis', 'offset', 'bounds']) assert.equal(Object.isFrozen(resolved[key]), true);
assert.throws(() => { resolved.axis[0] = 1; }, TypeError);
assert.throws(() => { resolved.mode = 0; }, TypeError);
assert.deepEqual(family.overrides({ mode: -0, axis: [0, Math.fround(0.1), 1] }),
  { mode: 0, axis: [0, Math.fround(0.1), 1] });
assert.deepEqual(family.overrides({ tint: '#123456' }), { tint: 0xff123456 | 0 });
assert.deepEqual(family.overrides({ tint: 0xffffffff }), { tint: -1 });
const signedZero = family.overrides({ axis: [-0, 0, 0], offset: [-0, 0] });
assert.equal(Object.is(signedZero.axis[0], -0), true);
assert.equal(Object.is(signedZero.axis[1], 0), true);
assert.equal(Object.is(signedZero.offset[0], -0), true);
const source = [0, 0.25, 1];
const copied = family.overrides({ axis: source });
source[0] = 1;
assert.deepEqual(copied.axis, [0, 0.25, 1]);
assert.equal(Object.isFrozen(copied.axis), true);

// Signed int32 contract: reject fractional, out-of-range, non-number, unsafe widths and bad metadata ranges.
for (const value of [1.5, 4, -3, NaN, Infinity, -Infinity, -0.1, '2', true, null, 2n,
  0x80000000, -0x80000001, Number.MAX_SAFE_INTEGER + 1]) {
  assert.throws(() => family.overrides({ mode: value }));
}
for (const value of [-2, 3, 0, -0, 2147483647, -2147483648]) {
  const wide = materials.define({ ...clone(), parameters: [
    { name: 'mode', unit: 'VALUE', kind: 'int', defaultValue: 0, range: null },
  ] });
  assert.equal(wide.overrides({ mode: value }).mode, value === 0 ? 0 : value);
}
const intRanges = [[-2147483648, 2147483647], [0, 0], [3, 3], [-2, 3]];
for (const range of intRanges) {
  const valid = clone(); valid.parameters[0].range = range; valid.parameters[0].defaultValue = range[0];
  assert.deepEqual(materials.define(valid).metadata.parameters[0].range, range);
}
for (const range of [[1, 0], [0, 2147483648], [-2147483649, 0], [0.5, 2], [0, 1.5], [0], [0, 1, 2],
  [NaN, 1], ['0', 1]]) {
  const invalid = clone(); invalid.parameters[0].range = range;
  assert.throws(() => materials.define(invalid));
}
const intDefault = clone(); intDefault.parameters[0].defaultValue = 1.5;
assert.throws(() => materials.define(intDefault));
const intDefaultRange = clone(); intDefaultRange.parameters[0].defaultValue = 4;
assert.throws(() => materials.define(intDefaultRange));
const intDefaultOverflow = clone(); intDefaultOverflow.parameters[0].defaultValue = 2147483648;
assert.throws(() => materials.define(intDefaultOverflow));

// Vector contract: exact tuple length, each component finite/in range, immutable nested snapshots.
for (const [name, value] of [['axis', [0, 0.5]], ['axis', [0, 0.5, 1, 1]], ['axis', [0, 0.5, 1.1]],
  ['axis', [0, -0.1, 1]], ['axis', [0, 0.5, NaN]], ['axis', [0, 0.5, Infinity]], ['axis', [0, '0.5', 1]],
  ['axis', [0, 0.5, true]], ['axis', [0, 0.5, null]], ['axis', null], ['axis', '0 0.5 1'], ['axis', 1],
  ['offset', [-4]], ['offset', [-4, 4, 0]], ['offset', [-5, 0]], ['offset', [0, 5]],
  ['bounds', [0, 0, 0]], ['bounds', [0, 0, 0, 2]]]) {
  assert.throws(() => family.overrides({ [name]: value }));
}
const sparse = [0, 0.5, 1]; delete sparse[1];
assert.throws(() => family.overrides({ axis: sparse }));
const extra = [0, 0.5, 1]; extra.extra = 1;
assert.throws(() => family.overrides({ axis: extra }));
const symbol = [0, 0.5, 1]; symbol[Symbol('extra')] = 1;
assert.throws(() => family.overrides({ axis: symbol }));
const accessor = [0, 0.5, 1];
Object.defineProperty(accessor, '1', { enumerable: true, get() { throw new Error('read getter'); } });
assert.throws(() => family.overrides({ axis: accessor }));
for (const value of [0, 0.05, 0.1, 0.5, 1]) {
  const result = family.overrides({ axis: [value, value, value] }).axis;
  assert.deepEqual(result, [Math.fround(value), Math.fround(value), Math.fround(value)]);
  assert.equal(Object.isFrozen(result), true);
}
for (const patch of [
  { defaultValue: [0, 0.5] }, { defaultValue: [0, 0.5, 1, 1] }, { defaultValue: [0, 0.5, 1.5] },
  { defaultValue: [0, -0.1, 1] }, { defaultValue: [0, 0.1, 1] }, { defaultValue: [0, NaN, 1] },
  { defaultValue: [0, '0.5', 1] }, { range: [1, 0] }, { range: [0, 0.5, 1] }, { range: ['0', 1] },
]) {
  const invalid = clone(); Object.assign(invalid.parameters[1], patch);
  assert.throws(() => materials.define(invalid));
}
for (const kind of ['vec2', 'vec3', 'vec4']) {
  const length = Number(kind.slice(3));
  const entries = Array.from({ length }, (_, index) => index / 4);
  const valid = materials.define({ ...clone(), parameters: [
    { name: 'value', unit: 'SCALAR', kind, defaultValue: entries, range: [0, 1] },
  ] });
  assert.deepEqual(valid.overrides({ value: entries }).value, entries.map(Math.fround));
}
for (const unit of ['SCALAR', 'FRACTION', 'LOGICAL_PX', 'DEGREES', 'NANOMETRES']) {
  const valid = clone(); valid.parameters[1].unit = unit;
  assert.equal(materials.define(valid).metadata.parameters[1].unit, unit);
}
for (const unit of ['ARGB', 'VALUE', 'METRES', 'scalar', '', null]) {
  const invalid = clone(); invalid.parameters[1].unit = unit;
  assert.throws(() => materials.define(invalid));
}
const invalidUnitInt = clone(); invalidUnitInt.parameters[0].unit = 'ARGB';
assert.throws(() => materials.define(invalidUnitInt));

// Existing ARGB, bool and float metadata semantics stay unchanged.
for (const value of ['#abc', '#1234567', 1.2, 0x100000000, -0x80000001, true, null]) {
  assert.throws(() => family.overrides({ tint: value }));
}
for (const value of [1, 'true', null]) assert.throws(() => family.overrides({ enabled: value }));
for (const value of ['1', true, null, NaN, Infinity, 1.01, -0.1]) assert.throws(() => family.overrides({ strength: value }));
assert.equal(materials.define({ ...clone(), parameters: [
  { name: 'flag', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null },
] }).metadata.parameters.length, 1);

const tracked = renderTracked(ctx => family.overrides({
  mode: ctx.props.mode, axis: ctx.props.axis,
}), { props: { mode: 2, axis: [0, 0.5, 1], unrelated: 1 } });
assert.deepEqual(tracked.tree, { mode: 2, axis: [0, 0.5, 1] });
assert.ok(tracked.tree.axis && Object.isFrozen(tracked.tree.axis));
assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' &&
  JSON.stringify(path) === JSON.stringify(['props', 'mode'])));
assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' &&
  JSON.stringify(path) === JSON.stringify(['props', 'axis', '0'])));
assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' &&
  JSON.stringify(path) === JSON.stringify(['props', 'axis', '1'])));
assert.equal(tracked.dependencies.some(([kind, path]) => kind === 'value' &&
  JSON.stringify(path) === JSON.stringify(['props', 'unrelated'])), false);

let getterReads = 0;
assert.throws(() => family.overrides({ get mode() { getterReads++; return 1; } }));
assert.equal(getterReads, 0);
const inconsistent = new Proxy({ mode: 1 }, {
  get(target, key, receiver) { return key === 'mode' ? 2 : Reflect.get(target, key, receiver); }
});
assert.throws(() => family.overrides(inconsistent));
console.log('typed material values authoring: OK');
