/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { materials } from '../../src/main/resources/assets/combatant/ui/api/materials.js';

const metadata = {
  id: 'test:material/family',
  parameters: [
    { name: 'strength', unit: 'FRACTION', kind: 'float', defaultValue: .5, range: [0, 1] },
    { name: 'offset', unit: 'LOGICAL_PX', kind: 'float', defaultValue: -2, range: null },
    { name: 'tint', unit: 'ARGB', kind: 'argb', defaultValue: -1, range: null },
    { name: 'enabled', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null },
  ],
  defaultInputs: { lighting: 'NONE', explicitBackdrop: false, materialTexture: false },
};
const clone = () => structuredClone(metadata);
const family = materials.define(metadata);
assert.ok(Object.isFrozen(family.metadata.parameters[0].range));
assert.ok(Object.isFrozen(family.metadata.defaultInputs));
assert.equal(family.overrides(), family.overrides({}));
assert.deepEqual(family.overrides({ strength: .2, tint: '#80123456', enabled: false }),
  { strength: Math.fround(.2), tint: 0x80123456 | 0, enabled: false });
assert.deepEqual(family.overrides({ tint: '#123456' }), { tint: 0xff123456 | 0 });
assert.deepEqual(family.overrides({ tint: 0xffffffff }), { tint: -1 });
assert.equal(family.overrides({ strength: 1 + Number.EPSILON }).strength, 1);
assert.ok(Object.is(family.overrides({ offset: -0 }).offset, -0));
assert.ok(Object.isFrozen(family.overrides({ enabled: true })));
for (const value of ['1', null, undefined, true, NaN, Infinity, 1e-100, 1.01, -.1, 1n]) {
  assert.throws(() => family.overrides({ strength: value }));
}
for (const tint of ['#abc', '#1234567', '#12345z', 1.2, 0x100000000, -0x80000001, true, null]) {
  assert.throws(() => family.overrides({ tint }));
}
for (const value of [{ enabled: 1 }, { enabled: 'true' }, { texture: 'foreign' }, { id: 'foreign' },
  { [Symbol('foreign')]: 1 }]) {
  assert.throws(() => family.overrides(value));
}
let getterReads = 0;
assert.throws(() => family.overrides({ get strength() { getterReads++; return .5; } }));
assert.equal(getterReads, 0);
const accessor = clone();
Object.defineProperty(accessor.parameters[0], 'defaultValue', { enumerable: true, get() { getterReads++; return .5; } });
assert.throws(() => materials.define(accessor));
assert.equal(getterReads, 0);
const duplicate = clone(); duplicate.parameters.push(duplicate.parameters[0]);
assert.throws(() => materials.define(duplicate));
const holes = clone(); delete holes.parameters[0]; assert.throws(() => materials.define(holes));
const invalid = clone(); invalid.parameters[0].range = [1, 0]; assert.throws(() => materials.define(invalid));
const invalidDefault = clone(); invalidDefault.parameters[0].defaultValue = .2;
assert.throws(() => materials.define(invalidDefault));
const unsupported = clone(); unsupported.parameters[0].kind = 'texture'; assert.throws(() => materials.define(unsupported));
const invalidUnit = clone(); invalidUnit.parameters[2].unit = 'VALUE'; assert.throws(() => materials.define(invalidUnit));
const invalidInputs = clone(); invalidInputs.defaultInputs.materialTexture = 1; assert.throws(() => materials.define(invalidInputs));
const huge = clone(); huge.parameters = new Array(257).fill(metadata.parameters[0]); assert.throws(() => materials.define(huge));
const changed = clone(); changed.parameters[0].range[1] = .5; changed.parameters[0].defaultValue = .25;
const replaced = materials.define(changed);
assert.throws(() => replaced.overrides({ strength: .8 }));
metadata.parameters[0].range[1] = 0; metadata.defaultInputs.lighting = 'OTHER';
assert.equal(family.metadata.defaultInputs.lighting, 'NONE');
assert.equal(family.overrides({ strength: .8 }).strength, Math.fround(.8));
const special = materials.define({ ...clone(), parameters: [{ name: '__proto__', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null }] });
const overrides = special.overrides({ ['__proto__']: false });
assert.equal(Object.getPrototypeOf(overrides), Object.prototype);
assert.equal(Object.getOwnPropertyDescriptor(overrides, '__proto__').value, false);
