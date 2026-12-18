/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { materials } from '../../src/main/resources/assets/combatant/ui/api/materials.js';
import { renderTracked } from '../../src/main/resources/assets/combatant/ui/api/dependency_tracking.js';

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
const decorated = clone(); decorated.parameters.extra = true;
assert.throws(() => materials.define(decorated), TypeError);
const symbolRange = clone(); symbolRange.parameters[0].range[Symbol('extra')] = 1;
assert.throws(() => materials.define(symbolRange), TypeError);
const hiddenRange = clone(); Object.defineProperty(hiddenRange.parameters[0].range, '0', { enumerable: false });
assert.throws(() => materials.define(hiddenRange), TypeError);
const inconsistent = new Proxy({ strength: .25 }, {
  get(target, key, receiver) { return key === 'strength' ? .75 : Reflect.get(target, key, receiver); }
});
assert.throws(() => family.overrides(inconsistent), TypeError);
const tracked = renderTracked(ctx => materials.define(ctx.props.material).overrides({ strength: ctx.props.level }),
  { props: { material: clone(), level: .25 } });
assert.deepEqual(tracked.tree, { strength: .25 });
for (const path of [['props','material','parameters','0','range','0'],
  ['props','material','parameters','0','defaultValue'], ['props','level']]) {
  assert.ok(tracked.dependencies.some(([kind, observed]) => kind === 'value' &&
    JSON.stringify(observed) === JSON.stringify(path)));
}
const invalid = clone(); invalid.parameters[0].range = [1, 0]; assert.throws(() => materials.define(invalid));
const invalidDefault = clone(); invalidDefault.parameters[0].defaultValue = .2;
assert.throws(() => materials.define(invalidDefault));
const unsupported = clone(); unsupported.parameters[0].kind = 'texture'; assert.throws(() => materials.define(unsupported));
const invalidUnit = clone(); invalidUnit.parameters[2].unit = 'VALUE'; assert.throws(() => materials.define(invalidUnit));
for (const unit of ['SCALAR', 'FRACTION', 'LOGICAL_PX', 'DEGREES', 'NANOMETRES']) {
  const valid = clone(); valid.parameters[0].unit = unit;
  assert.equal(materials.define(valid).metadata.parameters[0].unit, unit);
}
for (const unit of ['ARGB', 'VALUE', 'METRES', 'scalar', '', null]) {
  const invalid = clone(); invalid.parameters[0].unit = unit;
  assert.throws(() => materials.define(invalid), TypeError);
}
for (const lighting of ['NONE', 'CAPTURED_SCENE', 'CURRENT_TARGET']) {
  const valid = clone(); valid.defaultInputs.lighting = lighting;
  assert.equal(materials.define(valid).metadata.defaultInputs.lighting, lighting);
}
for (const lighting of ['OTHER', 'none', '', null, 0]) {
  const invalid = clone(); invalid.defaultInputs.lighting = lighting;
  assert.throws(() => materials.define(invalid), TypeError);
}
const invalidInputs = clone(); invalidInputs.defaultInputs.materialTexture = 1; assert.throws(() => materials.define(invalidInputs));
const huge = clone(); huge.parameters = new Array(257).fill(metadata.parameters[0]); assert.throws(() => materials.define(huge));
const changed = clone(); changed.parameters[0].range[1] = .5; changed.parameters[0].defaultValue = .25;
const replaced = materials.define(changed);
assert.throws(() => replaced.overrides({ strength: .8 }));
metadata.parameters[0].range[1] = 0; metadata.defaultInputs.lighting = 'OTHER';
assert.equal(family.metadata.defaultInputs.lighting, 'NONE');
assert.equal(family.overrides({ strength: .8 }).strength, Math.fround(.8));
metadata.defaultInputs.lighting = 'NONE';
const special = materials.define({ ...clone(), parameters: [{ name: '__proto__', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null }] });
const overrides = special.overrides({ ['__proto__']: false });
assert.equal(Object.getPrototypeOf(overrides), Object.prototype);
assert.equal(Object.getOwnPropertyDescriptor(overrides, '__proto__').value, false);

// This authoring helper uses the canonical root modifier pipeline, not a second
// node normalizer or a material registry. The original owner publication still admits it.
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
const original = ui.panel({ key: 'material-root', style: { backgroundColor: '#ffffff' },
  meta: { marker: 'retained' }, children: [ui.text('label')] });
const authored = { strength: .2, tint: '#80123456', enabled: false };
const modifier = family.background(authored);
authored.strength = .7;
const projected = ui.modify(original, modifier);
assert.notEqual(projected, original);
for (const name of ['type', 'key', 'class', 'style', 'props', 'events', 'children']) {
  assert.equal(projected[name], original[name]);
}
assert.deepEqual(original.meta, { marker: 'retained' });
assert.deepEqual(projected.meta, { marker: 'retained', overrides: {
  strength: Math.fround(.2), tint: 0x80123456 | 0, enabled: false } });
assert.ok(Object.isFrozen(projected.meta.overrides));
assert.equal(ui.modify(original, modifier).meta.overrides, projected.meta.overrides);
assert.deepEqual(ui.modify(original, family.background()).meta.overrides, {});
const layered = ui.modify(original, modifier, ui.styleModifier({ padding: 5 }));
assert.equal(layered.style.paddingLeft, 5);
assert.equal(layered.meta.overrides, projected.meta.overrides);
assert.throws(() => ui.modify(projected, family.background()), TypeError);
assert.throws(() => family.background({ strength: 2 }), RangeError);
assert.throws(() => family.background({ tint: 1.5 }), TypeError);
for (const key of ['backgroundMaterial', 'backgroundPaint']) {
  const conflicting = ui.panel({ props: { [key]: null } });
  assert.throws(() => ui.modify(conflicting, modifier), TypeError);
}
const conflictingMeta = ui.panel({ meta: { overrides: undefined } });
assert.throws(() => ui.modify(conflictingMeta, modifier), TypeError);
const getterMeta = ui.panel({ meta: { get marker() { getterReads++; return 'invalid'; } } });
assert.throws(() => ui.modify(getterMeta, modifier), TypeError);
assert.equal(getterReads, 0);
const specialMeta = ui.modify(ui.panel({ meta: { ['__proto__']: 'marker' } }), modifier).meta;
assert.equal(Object.getPrototypeOf(specialMeta), Object.prototype);
assert.equal(Object.getOwnPropertyDescriptor(specialMeta, '__proto__').value, 'marker');
const trackedBackground = renderTracked(ctx => ui.modify(original,
  family.background({ strength: ctx.props.level })), { props: { level: .4 } });
assert.equal(trackedBackground.tree.meta.overrides.strength, Math.fround(.4));
assert.ok(trackedBackground.dependencies.some(([kind, path]) => kind === 'value' &&
  JSON.stringify(path) === JSON.stringify(['props', 'level'])));

const MaterialPanel = ui.component('MaterialPanel', {}, (props, scope) =>
  ui.panel({ key: scope.key, meta: { marker: props.label }, children: [ui.text(props.label)] }));
const semantic = MaterialPanel({ key: 'stable', label: 'first' });
const materialSemantic = ui.modify(semantic, modifier);
assert.equal(materialSemantic.key, semantic.key);
assert.equal(materialSemantic.children, semantic.children);
assert.equal(materialSemantic.meta.marker, 'first');
