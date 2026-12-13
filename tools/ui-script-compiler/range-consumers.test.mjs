/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

// Bootstrap the actual authoring contract, as the host does. Do not stub node factories.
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
function child(node, key) {
  if (node.key === key) return node;
  for (const nested of node.children) {
    const found = child(nested, key);
    if (found) return found;
  }
}
for (const [min, max, value, fraction] of [
  [0, 100, 50, 0.5], [0, 0.00005, 0.000025, 0.5], [5, 5, 8, 0], [5, 3, 4, 0],
  [0, 1, -1, 0], [0, 1, 2, 1], [-Number.MAX_VALUE, Number.MAX_VALUE, 0, 0.5],
  [0, 2 * Number.MIN_VALUE, Number.MIN_VALUE, 0.5],
]) {
  const slider = SpectrumSlider.render({ key: 's', width: 200, min, max, value, onClick: 'test:slider' });
  eq(child(slider, 's:fill').style.width, 176 * fraction);
  eq(child(slider, 's:thumb').style.left, 2 + 176 * fraction);
  eq(slider.events.click, 'test:slider');
  const bar = SpectrumProgressBar.render({ key: 'b', width: 200, min, max, value });
  eq(child(bar, 'b:paint:fill').style.width, 200 * fraction);
  eq(child(bar, 'b:value').props.text, Math.round(fraction * 100) + '%');
  const meter = SpectrumMeter.render({ key: 'm', width: 200, min, max, value });
  eq(child(meter, 'm:paint:fill').style.width, 200 * fraction);
  const circle = SpectrumProgressCircle.render({ key: 'c', minValue: min, maxValue: max, value });
  eq(circle.children.length, 2);
  eq(child(circle, 'c:value').props.endAngle, -90 + fraction * 360);
  if (fraction === 0) eq(child(circle, 'c:value').props.stroke, '#00000000');
}
const indeterminate = SpectrumProgressCircle.render({ key: 'i', minValue: 5, maxValue: 5, value: 5, indeterminate: true, phase: 0.25 });
eq(indeterminate.children.length, 2);
eq(child(indeterminate, 'i:value').props.endAngle, 120);
console.log(`range-consumers: ${checks} assertions passed (${globalThis.__combatant_ui_validation ? 'strict' : 'release'})`);
