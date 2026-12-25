/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { color, paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import { clampColor, hsvToRgb, rgbHex, hsvHex, opacityHex, argbToHsv } from '../../src/main/resources/assets/combatant/ui/api/kits/adobe/spectrum2/color-utils.js';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { SpectrumColorSlider } = await import(new URL('kits/adobe/spectrum2/color-slider.js', api));
const { SpectrumColorWheel } = await import(new URL('kits/adobe/spectrum2/color-wheel.js', api));

let checks = 0;
const eq = (actual, expected) => { assert.deepEqual(actual, expected); checks++; };
const bad = fn => { assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError); checks++; };

// The actual modules link, without replacement implementations of the paint contract.
eq(typeof SpectrumColorSlider.render, 'function');
eq(typeof SpectrumColorWheel.render, 'function');
eq(color.normalize('#abcdef'), '#FFABCDEF');
eq(color.fromRgb(255, 0, 128, 0), '#00FF0080');
eq(color.fromRgb(0.5, 127.5, 254.5, 127.5), '#800180FF');
eq(color.toRgba('#00123456'), [0x12, 0x34, 0x56, 0]);
eq(color.toRgba('#ABCDEF'), [0xab, 0xcd, 0xef, 255]);
eq(color.fromArgb(-1), '#FFFFFFFF');
eq(color.toArgbInt('#FFFFFFFF'), -1);
eq(color.withAlphaByte('#00123456', 255), '#FF123456');
eq(color.alphaByte('#80123456'), 128);
eq(color.clamp(-2, 0, 100), 0);
eq(color.clamp(102, 0, 100), 100);
eq(color.clamp(20.5, 0, 100), 20.5);
eq(color.wrapHue(-60), 300);
eq(color.wrapHue(720), 0);
eq(color.wrapHue(-0), 0);
for (const [hue, expected] of [[0, '#FFFF0000'], [60, '#FFFFFF00'], [120, '#FF00FF00'],
  [180, '#FF00FFFF'], [240, '#FF0000FF'], [300, '#FFFF00FF'], [360, '#FFFF0000']]) {
  eq(color.fromHsv(hue, 100, 100), expected);
  eq(hsvHex(hue, 100, 100), expected);
  eq(color.hsvToRgb(hue, 100, 100), color.toRgba(expected).slice(0, 3));
}
eq(color.fromHsv(-60, 100, 100, 50), '#80FF00FF');
eq(color.fromHsv(120, 100, 100, 0), '#0000FF00');
eq(color.toHsv('#FF000000'), { hue: 0, saturation: 0, brightness: 0, alpha: 100 });
eq(color.toHsv('#FF000000', 245).hue, 245);
eq(color.toHsv('#00808080', -60).hue, 300);
eq(color.toHsv('#FF00FF00', 245).hue, 120);
eq(color.toHsv('#00123456').alpha, 0);
eq(color.fromHsv(240, 0, 50, 0), '#00808080');

// Both channel families must reject coercion, infinities and out-of-range values.
for (const invalid of [NaN, Infinity, -Infinity, '10', null, undefined, true, {}, 10n]) {
  bad(() => color.fromRgb(invalid, 0, 0));
  bad(() => color.fromRgb(0, invalid, 0));
  bad(() => color.fromRgb(0, 0, invalid));
  bad(() => color.fromHsv(invalid, 0, 0));
  bad(() => color.fromHsv(0, invalid, 0));
  bad(() => color.fromHsv(0, 0, invalid));
  bad(() => color.wrapHue(invalid));
  bad(() => color.clamp(invalid, 0, 100));
  if (invalid !== undefined) {
    bad(() => color.fromRgb(0, 0, 0, invalid));
    bad(() => color.fromHsv(0, 0, 0, invalid));
    bad(() => color.toHsv('#000000', invalid));
  }
}
for (const invalid of [-1, 255.001]) {
  bad(() => color.fromRgb(invalid, 0, 0));
  bad(() => color.fromRgb(0, 0, 0, invalid));
}
for (const invalid of [-1, 100.001]) {
  bad(() => color.fromHsv(0, invalid, 0));
  bad(() => color.fromHsv(0, 0, invalid));
  bad(() => color.fromHsv(0, 0, 0, invalid));
}
for (const invalid of ['123456', '#123', '#12345678\n', '#GG112233', '#1234567', '0xFFFFFFFF']) {
  bad(() => color.toHsv(invalid));
  bad(() => color.toRgba(invalid));
}
bad(() => color.clamp(1, 2, 0));
bad(() => color.clamp(1, NaN, 0));

// Every alpha byte survives a round trip, including invisible straight RGB values.
function roundTrip(packed) {
  const value = color.fromArgb(packed);
  const hsva = color.toHsv(value);
  eq(color.fromHsv(hsva.hue, hsva.saturation, hsva.brightness, hsva.alpha), value);
  eq(color.fromRgb(...color.toRgba(value)), value);
}
for (let alpha = 0; alpha < 256; alpha++) {
  roundTrip((alpha << 24) | 0x123456);
  roundTrip((alpha << 24) | (alpha << 16) | (alpha << 8) | alpha);
}
for (let r = 0; r <= 255; r += 17) for (let g = 0; g <= 255; g += 17) for (let b = 0; b <= 255; b += 17) {
  roundTrip(((r ^ g ^ b) << 24) | (r << 16) | (g << 8) | b);
}
let random = 0x4c510c8d;
for (let i = 0; i < 50000; i++) {
  random = (Math.imul(random, 1664525) + 1013904223) | 0;
  roundTrip(random);
}

// Existing Spectrum presentation chooses clipping and white fallback explicitly.
eq(clampColor(NaN, 0, 100), 0);
eq(rgbHex(-2, 127.5, 300), '#FF0080FF');
eq(hsvToRgb(120, 150, 100), [0, 255, 0]);
eq(hsvHex(120, 150, 100), '#FF00FF00');
eq(opacityHex(120, 100, 100, 50), '#8000FF00');
eq(opacityHex(120, 100, 100, -1), '#0000FF00');
eq(opacityHex(120, 100, 100, 120), '#FF00FF00');
for (const value of ['#80123456', '0x80123456', '80123456']) eq(argbToHsv(value), color.toHsv('#80123456'));
for (const value of ['#123456', '0x123456', '123456']) eq(argbToHsv(value), color.toHsv('#123456'));
for (const value of ['', '#12', 'not a color', null, 123456]) eq(argbToHsv(value), color.toHsv('#FFFFFFFF'));
eq(paint.solid(color.fromHsv(0, 100, 100)), { fill: '#FFFF0000' });
eq(paint.linear(color.fromRgb(255, 0, 0, 0), color.fromRgb(255, 0, 0)),
  { startColor: '#00FF0000', endColor: '#FFFF0000', angle: 90, offset: 0 });
console.log(`Color value contract: ${checks} assertions passed.`);
