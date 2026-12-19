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
function find(node, key) {
  if (node.key === key) return node;
  for (const child of node.children) {
    const found = find(child, key);
    if (found) return found;
  }
}
const base = {
  key: 'chart',
  label: 'CPU and memory history',
  description: 'Two series over six slots.',
  width: 240,
  height: 80,
  historySlots: 6,
  yDomain: [0, 10],
  series: [
    { key: 'cpu', label: 'CPU', values: [1, 2, 3], stroke: paint.solid('#3399FF'), strokeWidth: 2 },
    { key: 'memory', label: 'Memory', values: [4, 5, 6], stroke: paint.linear('#00000000', '#803399FF'),
      fill: paint.solid('#223399FF'), baselineValue: 0 },
  ],
};

const chart = visualization.chart(base);
passive(chart);
assert.equal(chart.type, 'vector');
assert.equal(chart.key, 'chart');
assert.equal(chart.style.width, 240);
assert.equal(chart.style.height, 80);
assert.equal(chart.props.yAxis, 'up');
assert.equal(chart.props.preserveAspectRatio, 'none');
assert.deepEqual(chart.props.viewBox, [0, 0, 5, 10]);
assert.deepEqual(chart.meta.accessibility, {
  role: 'img', label: base.label, description: base.description,
  series: [{ key: 'cpu', label: 'CPU' }, { key: 'memory', label: 'Memory' }],
});
assert.ok(Object.isFrozen(chart.meta.accessibility));
assert.ok(Object.isFrozen(chart.meta.accessibility.series));
assert.ok(chart.meta.accessibility.series.every(Object.isFrozen));
assert.deepEqual(chart.children.map(child => child.key), ['chart:series:cpu', 'chart:series:memory']);
const cpu = find(chart, 'chart:series:cpu');
const memory = find(chart, 'chart:series:memory');
assert.equal(cpu.type, 'path');
assert.equal(cpu.props.values.length, 3);
assert.deepEqual(cpu.props.values, [1, 2, 3]);
assert.ok(Object.isFrozen(cpu.props.values));
assert.equal(cpu.props.historySlots, 6);
assert.equal(cpu.props.stroke, '#FF3399FF');
assert.equal(cpu.props.strokeWidth, 2);
assert.equal(cpu.props.area, undefined);
assert.equal(memory.props.stroke, undefined);
assert.equal(memory.props.strokeStartColor, '#00000000');
assert.equal(memory.props.strokeEndColor, '#803399FF');
assert.equal(memory.props.area, true);
assert.equal(memory.props.baselineValue, 0);
assert.equal(memory.props.fill, '#223399FF');

// Empty and single-value series remain native paths; no fabricated geometry or markers.
const sparseSeries = visualization.chart({ ...base, series: [
  { key: 'empty', label: 'Empty', values: [], stroke: paint.solid('#ffffff') },
  { key: 'one', label: 'One', values: [5], stroke: paint.solid('#ffffff') },
] });
passive(sparseSeries);
assert.deepEqual(sparseSeries.children[0].props.values, []);
assert.deepEqual(sparseSeries.children[1].props.values, [5]);
assert.deepEqual(sparseSeries.children.map(child => child.key), ['chart:series:empty', 'chart:series:one']);

// Series and input data stay detached; updates change values without changing identities.
const input = [1, 2, 3];
const first = visualization.chart({ ...base, series: [{ key: 'cpu', label: 'CPU', values: input,
  stroke: paint.solid('#3399FF') }] });
input.push(9);
assert.deepEqual(first.children[0].props.values, [1, 2, 3]);
const updated = visualization.chart({ ...base, series: [{ key: 'cpu', label: 'CPU', values: [3, 2, 1],
  stroke: paint.solid('#3399FF') }] });
assert.equal(first.key, updated.key);
assert.equal(first.children[0].key, updated.children[0].key);
assert.deepEqual(updated.children[0].props.values, [3, 2, 1]);
assert.deepEqual(first.children[0].props.values, [1, 2, 3]);

// Caller-supplied ticks lower to native vector lines/text; no scales or measured margins are calculated.
const ticked = visualization.chart({ ...base,
  yTicks: [{ value: 0, label: '0' }, { value: 5, label: '5' }, { value: 10 }],
  xTicks: [{ value: 0, label: 'now', color: '#ABCDEF' }, { value: 5, label: 'old' }],
  gridColor: '#334455', labelColor: '#FFEEDDCC', tickLabelSize: 11,
});
passive(ticked);
assert.deepEqual(ticked.children.map(child => child.key), [
  'chart:tick:y:0', 'chart:tick:y:1', 'chart:tick:y:2',
  'chart:tick:x:0', 'chart:tick:x:1',
  'chart:series:cpu', 'chart:series:memory',
  'chart:tick:y:0:label', 'chart:tick:y:1:label',
  'chart:tick:x:0:label', 'chart:tick:x:1:label',
]);
const yGrid = find(ticked, 'chart:tick:y:1');
assert.equal(yGrid.type, 'path');
assert.deepEqual(yGrid.props.points, [0, 5, 5, 5]);
assert.equal(yGrid.props.coordinateSpace, 'viewBox');
assert.equal(yGrid.props.stroke, '#FF334455');
assert.equal(yGrid.props.strokeWidth, 1);
const xGrid = find(ticked, 'chart:tick:x:0');
assert.deepEqual(xGrid.props.points, [0, 0, 0, 10]);
assert.equal(xGrid.props.stroke, '#FFABCDEF');
const yLabel = find(ticked, 'chart:tick:y:1:label');
assert.equal(yLabel.type, 'text');
assert.equal(yLabel.props.text, '5');
assert.equal(yLabel.props.vectorX, 0);
assert.equal(yLabel.props.vectorY, 5);
assert.equal(yLabel.props.textAnchor, 'start');
assert.equal(yLabel.props.verticalAnchor, 'middle');
assert.equal(yLabel.style.color, '#FFEEDDCC');
assert.equal(yLabel.style.fontSize, 11);
const xLabel = find(ticked, 'chart:tick:x:0:label');
assert.equal(xLabel.props.text, 'now');
assert.equal(xLabel.props.vectorX, 0);
assert.equal(xLabel.props.vectorY, 0);
assert.equal(xLabel.props.textAnchor, 'middle');
assert.equal(xLabel.props.verticalAnchor, 'bottom');
assert.equal(find(ticked, 'chart:tick:y:2:label'), undefined);

// Invalid series, ticks, domains and parameters reject before building a tree.
const invalidCharts = [
  { ...base, series: [] },
  { ...base, series: new Array(9).fill(base.series[0]) },
  { ...base, series: 'series' },
  { ...base, series: [base.series[0], base.series[0]] },
  { ...base, series: [{ ...base.series[0], key: '' }] },
  { ...base, series: [{ ...base.series[0], label: ' ' }] },
  { ...base, series: [{ ...base.series[0], extra: true }] },
  { ...base, series: [{ key: 'a', label: 'A', values: [1], stroke: paint.solid('#ffffff'), onClick: 'x' }] },
  { ...base, series: [{ ...base.series[0], values: [1, null, 3] }] },
  { ...base, series: [{ ...base.series[0], values: new Array(7).fill(1) }] },
  { ...base, series: [{ ...base.series[0], stroke: paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff') }] },
  { ...base, series: [{ ...base.series[0], stroke: paint.linear('#00000000', '#803399FF', 0, 0) }] },
  { ...base, series: [{ ...base.series[0], baselineValue: 0 }] },
  { ...base, series: [{ ...base.series[0], fill: paint.solid('#223399FF'), baselineValue: 11 }] },
  { ...base, series: [{ ...base.series[0], curve: 'step' }] },
  { ...base, series: [{ ...base.series[0], lineCap: 'flat' }] },
  { ...base, series: [{ ...base.series[0], lineJoin: 'mitre' }] },
  { ...base, historySlots: 0 },
  { ...base, historySlots: 2049 },
  { ...base, yDomain: [1, 1] },
  { ...base, yDomain: [1, 0] },
  { ...base, width: 0 },
  { ...base, height: NaN },
  { ...base, tickLabelSize: 0 },
  { ...base, gridColor: 'red' },
  { ...base, labelColor: '#xyz' },
  { ...base, yTicks: [{ value: 11 }] },
  { ...base, yTicks: [{ value: 0 }, { value: 0 }] },
  { ...base, yTicks: [{ value: 5, label: '' }] },
  { ...base, yTicks: [{ value: 5, color: 'red' }] },
  { ...base, yTicks: [{ value: 5, extra: true }] },
  { ...base, yTicks: [{ value: NaN }] },
  { ...base, yTicks: [{ value: 5, label: 5 }] },
  { ...base, xTicks: [{ value: 6 }] },
  { ...base, xTicks: [{ value: -1 }] },
  { ...base, xTicks: new Array(33).fill(0).map((_, i) => ({ value: i / 4 })) },
  { ...base, yTicks: 'ticks' },
  { ...base, axes: [] },
  { ...base, xDomain: [0, 1] },
  { ...base, series: [{ key: 'cpu', label: 'CPU', values: [1, 2, 3], stroke: paint.solid('#3399FF') }],
    xTicks: [{ value: 0 }, { value: 5 }, { value: 5 }] },
];
for (const options of invalidCharts) {
  assert.throws(() => visualization.chart(options));
}
assert.throws(() => visualization.chart(null));
assert.throws(() => visualization.chart([]));

// Tracked reads accept proxies without retaining them or mutating the host snapshot.
const trackedValues = [1, 2, 3];
const trackedSeries = [{ key: 'cpu', label: 'CPU', values: trackedValues, stroke: paint.solid('#3399FF') }];
const trackedTicks = [{ value: 5, label: 'mid' }];
const tracked = renderTracked(ctx => visualization.chart({ ...base,
  series: ctx.props.series, yTicks: ctx.props.ticks, yDomain: ctx.props.domain }), {
  props: { series: trackedSeries, ticks: trackedTicks, domain: [0, 10] },
});
assert.deepEqual(find(tracked.tree, 'chart:series:cpu').props.values, [1, 2, 3]);
assert.equal(find(tracked.tree, 'chart:series:cpu').props.stroke, '#FF3399FF');
assert.equal(find(tracked.tree, 'chart:tick:y:0:label').props.text, 'mid');
assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' &&
  JSON.stringify(path) === JSON.stringify(['props', 'series', '0', 'values', '0'])));

// Passive chart guard rejects active descendants or root input changes.
assert.throws(() => ui.modify(chart, node => ({ ...node, children: [ui.button({ onClick: 'x' })] })), TypeError);
assert.throws(() => ui.modify(chart, node => ({ ...node, props: { ...node.props, interactive: true } })), TypeError);

console.log(`Chart authoring: ${globalThis.__combatant_ui_validation ? 'strict' : 'release'} OK`);
