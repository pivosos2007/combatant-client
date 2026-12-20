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
const { visualization } = await import(new URL('visualization.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

function passive(node) {
  assert.equal(node.props.interactive, false);
  assert.equal(node.props.pointerEvents, 'none');
  assert.equal(Object.keys(node.events).length, 0);
  for (const child of node.children) passive(child);
}
function structure(node) {
  return [node.type, node.key, node.children.map(structure)];
}
const base = {
  key: 'spark',
  label: 'CPU load history',
  description: 'Recent CPU load samples.',
  width: 120,
  height: 32,
  values: [1, 2, 3],
  historySlots: 8,
  yDomain: [0, 4],
  stroke: paint.solid('#3399FF'),
};

const spark = visualization.sparkline(base);
passive(spark);
assert.equal(spark.type, 'vector');
assert.equal(spark.key, 'spark');
assert.equal(spark.style.width, 120);
assert.equal(spark.style.height, 32);
assert.equal(spark.props.yAxis, 'up');
assert.equal(spark.props.preserveAspectRatio, 'none');
assert.deepEqual(spark.props.viewBox, [0, 0, 7, 4]);
assert.deepEqual(spark.meta.accessibility, { role: 'img', label: base.label, description: base.description });
assert.ok(Object.isFrozen(spark.meta.accessibility));
assert.equal(spark.children.length, 1);
const path = spark.children[0];
assert.equal(path.type, 'path');
assert.equal(path.key, 'spark:series');
assert.deepEqual(path.props.values, [1, 2, 3]);
assert.ok(Object.isFrozen(path.props.values));
assert.equal(path.props.historySlots, 8);
assert.equal(path.props.curve, 'linear');
assert.equal(path.props.stroke, '#FF3399FF');
assert.equal(path.props.strokeWidth, 1);
assert.equal(path.props.strokeLinecap, 'round');
assert.equal(path.props.strokeLinejoin, 'round');
assert.equal(path.props.area, undefined);
assert.equal(path.props.fill, undefined);
assert.equal(path.props.fillStartColor, undefined);
assert.equal(Object.keys(path.events).length, 0);

// Caller data is detached from the returned native declaration.
const source = [4, 5, 6];
const isolated = visualization.sparkline({ ...base, values: source, historySlots: 4 });
source.push(7);
assert.deepEqual(isolated.children[0].props.values, [4, 5, 6]);

// Empty and single-value series are valid native paths; no JS geometry or fallback marker is fabricated.
for (const values of [[], [5]]) {
  const node = visualization.sparkline({ ...base, values, historySlots: 4 });
  passive(node);
  assert.deepEqual(structure(node), ['vector', 'spark', [['path', 'spark:series', []]]]);
  assert.deepEqual(node.children[0].props.values, values);
  assert.equal(node.children[0].props.historySlots, 4);
  assert.deepEqual(node.children[0].children, []);
  assert.deepEqual(node.meta.accessibility, { role: 'img', label: base.label, description: base.description });
}

// Native paths have no subpath contract. Missing or non-finite samples must fail closed, never bridge.
for (const values of [[1, null, 3], [1, undefined, 3], [1, NaN, 3], [1, Infinity, 3], [1, -Infinity, 3],
  [1, '2', 3], [1, { value: 2 }, 3], [1, 2n, 3]]) {
  assert.throws(() => visualization.sparkline({ ...base, values }), /finite number|series gaps/);
}
assert.throws(() => visualization.sparkline({ ...base, values: [1, , 3] }), /dense|gaps/);
const decoratedValues = [1, 2, 3];
decoratedValues.extra = true;
assert.throws(() => visualization.sparkline({ ...base, values: decoratedValues }), /dense/);

// Explicit range changes lower to a changed native viewBox while preserving identity and data.
const narrow = visualization.sparkline({ ...base, yDomain: [0, 10] });
const wide = visualization.sparkline({ ...base, yDomain: [-5, 15] });
assert.deepEqual(narrow.props.viewBox, [0, 0, 7, 10]);
assert.deepEqual(wide.props.viewBox, [0, -5, 7, 20]);
assert.deepEqual(narrow.children[0].props.values, [1, 2, 3]);
assert.deepEqual(wide.children[0].props.values, [1, 2, 3]);
assert.equal(structure(narrow).join('|'), structure(wide).join('|'));
for (const yDomain of [[2, 1], [1, 1], [0, NaN], [0, Infinity], [0, '1'], [0], [0, 1, 2], '0 1', null]) {
  assert.throws(() => visualization.sparkline({ ...base, yDomain }));
}

// History updates replace only the native values; keys and history allocation stay stable.
const historyA = visualization.sparkline({ ...base, values: [1, 2, 3], historySlots: 5, yDomain: [0, 5] });
const historyB = visualization.sparkline({ ...base, values: [2, 3, 4, 5], historySlots: 5, yDomain: [0, 5] });
assert.equal(historyA.key, historyB.key);
assert.equal(historyA.children[0].key, historyB.children[0].key);
assert.deepEqual(historyA.children[0].props.values, [1, 2, 3]);
assert.deepEqual(historyB.children[0].props.values, [2, 3, 4, 5]);
assert.equal(historyB.children[0].props.historySlots, 5);
assert.notEqual(historyA, historyB);
assert.throws(() => visualization.sparkline({ ...base, values: [1, 2, 3], historySlots: 2, yDomain: [0, 5] }));
for (const historySlots of [0, -1, 1.5, NaN, 2049, '8']) {
  assert.throws(() => visualization.sparkline({ ...base, historySlots }));
}
assert.throws(() => visualization.sparkline({ ...base, values: new Array(2049).fill(1), historySlots: 2049 }), RangeError);

// Path paint stays on the existing paint module; gradients follow native path progress.
const gradientStroke = visualization.sparkline({ ...base,
  stroke: paint.linear('#00000000', '#803399FF'), strokeWidth: 2, curve: 'spline', lineCap: 'square', lineJoin: 'bevel' });
assert.equal(gradientStroke.children[0].props.stroke, undefined);
assert.equal(gradientStroke.children[0].props.strokeStartColor, '#00000000');
assert.equal(gradientStroke.children[0].props.strokeEndColor, '#803399FF');
assert.equal(gradientStroke.children[0].props.strokeWidth, 2);
assert.equal(gradientStroke.children[0].props.curve, 'spline');
assert.equal(gradientStroke.children[0].props.strokeLinecap, 'square');
assert.equal(gradientStroke.children[0].props.strokeLinejoin, 'bevel');
const solidArea = visualization.sparkline({ ...base, fill: paint.solid('#223399FF'), baselineValue: 1 });
assert.equal(solidArea.children[0].props.area, true);
assert.equal(solidArea.children[0].props.baselineValue, 1);
assert.equal(solidArea.children[0].props.fill, '#223399FF');
assert.equal(solidArea.children[0].props.fillStartColor, undefined);
const gradientArea = visualization.sparkline({ ...base, fill: paint.linear('#00000000', '#803399FF') });
assert.equal(gradientArea.children[0].props.area, true);
assert.equal(gradientArea.children[0].props.baselineValue, 0);
assert.equal(gradientArea.children[0].props.fill, undefined);
assert.equal(gradientArea.children[0].props.fillStartColor, '#00000000');
assert.equal(gradientArea.children[0].props.fillEndColor, '#803399FF');
for (const stroke of [paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff'),
  { start: '#ffffff' }, { fill: 'red' }, null, '#ffffff']) {
  assert.throws(() => visualization.sparkline({ ...base, stroke }));
}
assert.throws(() => visualization.sparkline({ ...base, stroke: paint.linear('#00000000', '#803399FF', 0, 0) }));
assert.throws(() => visualization.sparkline({ ...base, stroke: paint.linear('#00000000', '#803399FF', 90, 1) }), RangeError);
assert.throws(() => visualization.sparkline({ ...base, fill: paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff') }));
assert.throws(() => visualization.sparkline({ ...base, baselineValue: 1 }));
assert.throws(() => visualization.sparkline({ ...base, yDomain: [1, 10], fill: paint.solid('#223399FF') }), RangeError);

// Unsupported parameters and malformed options fail before any node is built.
for (const options of [null, undefined, [], 'spark']) {
  assert.throws(() => visualization.sparkline(options));
}
for (const patch of [{ key: '' }, { key: '  ' }, { label: '' }, { label: ' \t' }, { description: '' },
  { width: 0 }, { width: -1 }, { width: NaN }, { height: Infinity }, { strokeWidth: 0 }, { strokeWidth: -1 },
  { strokeWidth: NaN }, { curve: 'step' }, { lineCap: 'flat' }, { lineJoin: 'mitre' }, { historySlots: 1.2 },
  { stroke: undefined }, { values: '1,2' }, { axes: [] }, { spanGaps: true }, { smoothing: .5 },
  { yDomain: [0, 4], values: [1, 2, 3], baselineValue: 0 }]) {
  assert.throws(() => visualization.sparkline({ ...base, ...patch }), Error, JSON.stringify(patch));
}
const getterOptions = { ...base };
Object.defineProperty(getterOptions, 'width', { enumerable: true, get() { throw new Error('getter invoked'); } });
assert.throws(() => visualization.sparkline(getterOptions), TypeError);
const symbolOptions = { ...base, [Symbol('extra')]: true };
assert.throws(() => visualization.sparkline(symbolOptions), TypeError);

// Static graphics are guarded decoration; modifiers cannot turn them into interactive controls.
assert.throws(() => ui.modify(spark, node => ({ ...node, children: [ui.button({ onClick: 'x' })] })), TypeError);
assert.throws(() => ui.modify(spark, node => ({ ...node, props: { ...node.props, interactive: true } })), TypeError);
const noDescription = visualization.sparkline({ ...base, description: undefined });
assert.deepEqual(noDescription.meta.accessibility, { role: 'img', label: base.label });

// Tracked authoring reads from ctx props without retaining proxies or mutating the source.
const tracked = renderTracked(ctx => visualization.sparkline({ ...base,
  values: ctx.props.values, stroke: ctx.props.stroke, yDomain: ctx.props.domain }), {
  props: { values: [7, 8], stroke: paint.solid('#112233'), domain: [0, 10] },
});
assert.deepEqual(tracked.tree.children[0].props.values, [7, 8]);
assert.equal(tracked.tree.children[0].props.stroke, '#FF112233');
assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' &&
  JSON.stringify(path) === JSON.stringify(['props', 'values', '0'])));

// Gauge delegates measurement projection and arc rendering to progress; null/indeterminate is not a meter.
const gauge = visualization.gauge({ key: 'cpu', label: 'CPU usage', description: 'Current load.',
  value: 150, min: 0, max: 100, size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' });
passive(gauge);
assert.equal(gauge.key, 'cpu');
assert.deepEqual(gauge.meta.accessibility, { role: 'meter', label: 'CPU usage', description: 'Current load.',
  value: 100, min: 0, max: 100 });
assert.ok(Object.isFrozen(gauge.meta.accessibility));
assert.equal(gauge.style.width, 48);
assert.equal(gauge.style.height, 48);
assert.equal(gauge.children[0].key, 'cpu:track');
assert.equal(gauge.children[1].key, 'cpu:value');
assert.equal(gauge.children[1].props.stroke, '#FF3399FF');
assert.equal(gauge.children[1].props.endAngle - gauge.children[1].props.startAngle, 360);
const lower = visualization.gauge({ key: 'cpu', label: 'CPU usage', value: -10, min: 0, max: 100,
  size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' });
assert.equal(lower.meta.accessibility.value, 0);
assert.equal(lower.children[1].props.stroke, '#00000000');
for (const options of [
  { key: 'g', label: 'Gauge', value: null, size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' },
  { key: 'g', label: 'Gauge', value: 5, min: 0, max: 0, size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' },
  { key: 'g', label: 'Gauge', value: 5, min: 10, max: 5, size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' },
  { key: 'g', label: 'Gauge', value: 5, min: NaN, size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' },
  { key: 'g', label: 'Gauge', value: 5, sample: { startAngle: 0, sweepAngle: 90 }, size: 48, thickness: 6,
    track: '#334455', fill: '#FF3399FF' },
  { key: 'g', label: '', value: 5, size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' },
  { key: '', label: 'Gauge', value: 5, size: 48, thickness: 6, track: '#334455', fill: '#FF3399FF' },
]) {
  assert.throws(() => visualization.gauge(options));
}
assert.throws(() => ui.modify(gauge, node => ({ ...node, props: { ...node.props, interactive: true } })), TypeError);

console.log(`Visualization authoring: ${globalThis.__combatant_ui_validation ? 'strict' : 'release'} OK`);
