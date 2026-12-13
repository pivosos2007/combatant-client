/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { range } from '../../src/main/resources/assets/combatant/ui/api/range.js';
import { color } from '../../src/main/resources/assets/combatant/ui/api/paint.js';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
globalThis.ui = (await import(new URL('ui.js', api))).ui;
const kit = new URL('kits/adobe/spectrum2/', api);
const { SpectrumSlider } = await import(new URL('slider.js', kit));
const { SpectrumProgressBar } = await import(new URL('progress-bar.js', kit));
const { SpectrumProgressCircle } = await import(new URL('progress-circle.js', kit));
const { SpectrumMeter } = await import(new URL('meter.js', kit));

let checks = 0;
const eq = (actual, expected) => { assert.deepEqual(actual, expected); checks++; };
const ok = value => { assert.ok(value); checks++; };
const bad = (fn, error) => { assert.throws(fn, error); checks++; };
eq(color.clamp, range.clamp);
for (const type of [SpectrumSlider, SpectrumProgressBar, SpectrumProgressCircle, SpectrumMeter]) eq(typeof type.render, 'function');
eq(range.project(-1, 0, 100), { value: 0, fraction: 0 });
eq(range.project(101, 0, 100), { value: 100, fraction: 1 });
eq(range.project(1, -2, 2), { value: 1, fraction: 0.75 });
eq(range.project(100, 100, 100), { value: 100, fraction: 0 });
eq(range.project(101, 100, 100), { value: 100, fraction: 0 });
eq(range.project(99, 100, 100), { value: 100, fraction: 0 });
eq(range.project(0.000025, 0, 0.00005), { value: 0.000025, fraction: 0.5 });
eq(range.fraction(1 + Number.EPSILON, 1, 1 + Number.EPSILON), 1);
eq(range.fraction(Number.MIN_VALUE, 0, 2 * Number.MIN_VALUE), 0.5);
eq(range.fraction(0, -Number.MAX_VALUE, Number.MAX_VALUE), 0.5);
eq(range.fraction(Number.MAX_VALUE / 2, -Number.MAX_VALUE, Number.MAX_VALUE), 0.75);
eq(range.fraction(-Number.MAX_VALUE / 2, -Number.MAX_VALUE, Number.MAX_VALUE), 0.25);
eq(range.fraction(Number.MAX_VALUE, -Number.MAX_VALUE, Number.MAX_VALUE), 1);
eq(range.fraction(-Number.MAX_VALUE, -Number.MAX_VALUE, Number.MAX_VALUE), 0);
eq(range.fraction(-0, -0, 0), 0);
for (const f of [range.clamp, range.fraction, range.project]) {
  for (const invalid of [NaN, Infinity, -Infinity, '10', null, undefined, true, {}, 10n]) {
    bad(() => f(invalid, 0, 100), TypeError);
    bad(() => f(10, invalid, 100), TypeError);
    bad(() => f(10, 0, invalid), TypeError);
  }
  bad(() => f(0, 1, 0), RangeError);
}

// Deterministic samples: old finite positive-span arithmetic must remain identical
// wherever the old kit's artificial epsilon did not modify the bounds.
let seed = 0x3c6ef372;
function random() { seed = (Math.imul(seed, 1664525) + 1013904223) >>> 0; return seed / 0x100000000; }
for (let i = 0; i < 20000; i++) {
  const min = (random() - 0.5) * 1e6;
  const max = min + 1 + random() * 1e6;
  const value = min + (random() * 2 - 0.5) * (max - min);
  const expected = Math.min(max, Math.max(min, value));
  const ratio = (expected - min) / (max - min);
  eq(range.project(value, min, max), { value: expected, fraction: ratio });
  eq(range.fraction(value, min, max), ratio);
}

// Arbitrary binary64 endpoints, including extreme and subnormal exponents.
const buffer = new DataView(new ArrayBuffer(8));
function finiteDouble() {
  for (;;) {
    buffer.setUint32(0, Math.floor(random() * 0x100000000));
    buffer.setUint32(4, Math.floor(random() * 0x100000000));
    const value = buffer.getFloat64(0);
    if (Number.isFinite(value)) return value;
  }
}
for (let i = 0; i < 20000; i++) {
  const a = finiteDouble(), b = finiteDouble(), x = finiteDouble(), y = finiteDouble();
  const min = Math.min(a, b), max = Math.max(a, b);
  const p = range.project(Math.min(x, y), min, max);
  const q = range.project(Math.max(x, y), min, max);
  ok(Number.isFinite(p.value) && p.value >= min && p.value <= max);
  ok(Number.isFinite(q.value) && q.value >= min && q.value <= max);
  ok(Number.isFinite(p.fraction) && p.fraction >= 0 && p.fraction <= 1);
  ok(Number.isFinite(q.fraction) && q.fraction >= 0 && q.fraction <= 1);
  ok(p.fraction <= q.fraction);
  eq(range.fraction(min, min, max), 0);
  eq(range.fraction(max, min, max), min === max ? 0 : 1);
}
console.log(`range-values: ${checks} assertions passed`);
