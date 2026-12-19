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
const { paint } = await import(new URL('paint.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

let checks = 0;
const eq = (actual, expected) => { assert.deepEqual(actual, expected); checks++; };
const bad = (fn, expected = TypeError) => { assert.throws(fn, expected); checks++; };

eq(paint.path({ stroke: paint.solid('#3399ff'), strokeWidth: 2 }),
  { stroke: '#FF3399FF', strokeWidth: 2 });
eq(paint.path({ stroke: paint.solid('#3399ff') }), { stroke: '#FF3399FF' });
eq(paint.path({ stroke: paint.linear('#00000000', '#803399ff'), strokeWidth: 1.5 }),
  { strokeStartColor: '#00000000', strokeEndColor: '#803399FF', strokeWidth: Math.fround(1.5) });
eq(paint.path({ fill: paint.solid('#22aa33ff') }), { area: true, fill: '#22AA33FF' });
eq(paint.path({ fill: paint.solid('#22aa33ff'), baselineValue: 4 }),
  { area: true, fill: '#22AA33FF', baselineValue: 4 });
eq(paint.path({ fill: paint.linear('#00000000', '#803399ff'), baselineValue: -2 }),
  { area: true, fillStartColor: '#00000000', fillEndColor: '#803399FF', baselineValue: -2 });
eq(paint.path({ stroke: paint.solid('#ffffff'), fill: paint.solid('#11223344'), strokeWidth: 0, baselineValue: 0 }),
  { stroke: '#FFFFFFFF', strokeWidth: 0, area: true, fill: '#11223344', baselineValue: 0 });

const stroke = paint.solid('#3399ff');
const fill = paint.solid('#223399ff');
const result = paint.path({ stroke, fill, strokeWidth: 2, baselineValue: 1 });
assert.ok(Object.isFrozen(result));
eq(result.stroke, '#FF3399FF');
eq(result.fill, '#223399FF');
const path = ui.path({ key: 'paint-path', values: [1, 2, 3], historySlots: 4, ...result });
eq(path.type, 'path');
eq(path.props.stroke, '#FF3399FF');
eq(path.props.fill, '#223399FF');
eq(path.props.area, true);
eq(path.props.baselineValue, 1);
eq(path.props.strokeWidth, 2);

const tracked = renderTracked(ctx => paint.path({ stroke: ctx.props.stroke, fill: ctx.props.fill,
  baselineValue: ctx.props.baseline }), { props: { stroke, fill, baseline: 2 } });
eq(tracked.tree, { stroke: '#FF3399FF', area: true, baselineValue: 2, fill: '#223399FF' });
assert.ok(tracked.dependencies.some(([kind, p]) => kind === 'value' &&
  JSON.stringify(p) === JSON.stringify(['props', 'stroke', 'fill'])));
assert.ok(tracked.dependencies.some(([kind, p]) => kind === 'value' &&
  JSON.stringify(p) === JSON.stringify(['props', 'baseline'])));

for (const options of [null, undefined, [], 'path', 1, () => {}]) bad(() => paint.path(options));
for (const options of [{}, { strokeWidth: 1 }, { baselineValue: 0 }, { stroke: undefined }, { fill: undefined }]) {
  bad(() => paint.path(options));
}
for (const options of [{ unknown: 1 }, { stroke: stroke, extra: true }, { stroke: stroke, [Symbol('x')]: 1 }]) {
  bad(() => paint.path(options));
}
let accesses = 0;
const getterOptions = {};
Object.defineProperty(getterOptions, 'stroke', { enumerable: true, get() { accesses++; return stroke; } });
bad(() => paint.path(getterOptions));
const hiddenOptions = {};
Object.defineProperty(hiddenOptions, 'stroke', { enumerable: false, value: stroke });
bad(() => paint.path(hiddenOptions));
eq(accesses, 0);

for (const corner of [paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff')]) {
  bad(() => paint.path({ stroke: corner }));
  bad(() => paint.path({ fill: corner }));
}
bad(() => paint.path({ stroke: paint.linear('#00000000', '#803399ff', 0, 0) }));
bad(() => paint.path({ stroke: paint.linear('#00000000', '#803399ff', 90, 1) }), RangeError);
bad(() => paint.path({ fill: paint.linear('#00000000', '#803399ff', 45, 0) }));
bad(() => paint.path({ fill: paint.linear('#00000000', '#803399ff', NaN, 0) }));
bad(() => paint.path({ stroke: { fill: 'white' } }));
bad(() => paint.path({ stroke: { startColor: '#fff', endColor: '#000', angle: 90, offset: 0 } }));
for (const strokeWidth of [-1, NaN, Infinity, '2', null]) {
  bad(() => paint.path({ stroke, strokeWidth }), strokeWidth === -1 ? RangeError : TypeError);
}
for (const baselineValue of [NaN, Infinity, '0', null]) bad(() => paint.path({ fill, baselineValue }));

console.log(`Paint path authoring: ${checks} assertions passed (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
