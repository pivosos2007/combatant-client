/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, type UiNode, type UiVectorNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import { visualization, type UiChartAccessibility, type UiChartOptions, type UiChartPointSeries,
  type UiChartSlotSeries, type UiChartTick } from '../../src/main/resources/assets/combatant/ui/api/visualization.js';

const ticks: readonly UiChartTick[] = [{ value: 0, label: '0' }, { value: 50, label: '50' },
  { value: 100, label: '100', color: '#FF8899AA' }];
const xTicks: readonly UiChartTick[] = [{ value: 0, label: 'now' }, { value: 59, label: 'old' }];
const series: readonly UiChartSlotSeries[] = [
  { key: 'cpu', label: 'CPU', values: [10, 20, 30], stroke: paint.solid('#FF3399FF'), strokeWidth: 2 },
  { key: 'memory', label: 'Memory', values: [40, 50, 60], curve: 'spline',
    stroke: paint.linear('#00000000', '#803399FF'), fill: paint.solid('#223399FF'), baselineValue: 0,
    lineCap: 'round', lineJoin: 'bevel' },
];
const options: UiChartOptions = { key: 'usage', label: 'Usage history', description: 'CPU and memory.',
  width: 320, height: 120, historySlots: 60, yDomain: [0, 100], series, yTicks: ticks, xTicks,
  gridColor: '#66FFFFFF', labelColor: '#FFE6E6E6', tickLabelSize: 10 };
const chart: UiVectorNode = visualization.chart(options);
const node: UiNode = ui.panel({ key: 'host' }, chart);
const accessibility: UiChartAccessibility = { role: 'img', label: 'Usage history',
  series: [{ key: 'cpu', label: 'CPU' }] };
const pointSeries: readonly UiChartPointSeries[] = [
  { key: 'temperature', label: 'Temperature', values: [{ x: 0, y: 20 }, { x: 30, y: 25 }],
    stroke: paint.solid('#FF67C58A') },
];
const pointOptions: UiChartOptions = { key: 'temperature-chart', label: 'Temperature history',
  width: 240, height: 80, xDomain: [0, 60], yDomain: [0, 40], series: pointSeries,
  xTicks: [{ value: 0, label: 'now' }, { value: 60, label: '1h' }], yTicks: [{ value: 20, label: '20°' }] };
const pointChart: UiVectorNode = visualization.chart(pointOptions);

// @ts-expect-error chart series require an accessible label
visualization.chart({ ...options, series: [{ key: 'cpu', values: [1], stroke: paint.solid('#ffffff') }] });
// @ts-expect-error chart series require values
visualization.chart({ ...options, series: [{ key: 'cpu', label: 'CPU', stroke: paint.solid('#ffffff') }] });
// @ts-expect-error chart series require native path paint
visualization.chart({ ...options, series: [{ key: 'cpu', label: 'CPU', values: [1] }] });
// @ts-expect-error null gap markers are rejected by the chart series contract
visualization.chart({ ...options, series: [{ key: 'cpu', label: 'CPU', values: [1, null], stroke: paint.solid('#ffffff') }] });
// @ts-expect-error unknown chart series curve
visualization.chart({ ...options, series: [{ key: 'cpu', label: 'CPU', values: [1], stroke: paint.solid('#ffffff'), curve: 'step' }] });
// @ts-expect-error ticks use explicit data-space values and string labels
const badTick: UiChartTick = { value: 1, label: 1 };
// @ts-expect-error tick paint is a resolved color string, not a number
const badTickColor: UiChartTick = { value: 1, color: 0xff000000 };
// @ts-expect-error charts do not automatically derive scales or ticks
visualization.chart({ ...options, autoScale: true });
// @ts-expect-error unknown chart parameter
visualization.chart({ ...options, axes: [] });
// @ts-expect-error chart options are read-only
options.series = [];
// @ts-expect-error tick lists are read-only
ticks.push({ value: 1 });
// @ts-expect-error chart requires a nonblank context alternative by type
visualization.chart({ ...options, label: undefined });
// @ts-expect-error slot and explicit-point domains are mutually exclusive
visualization.chart({ ...options, xDomain: [0, 100] });
// @ts-expect-error explicit point values require both finite coordinates
visualization.chart({ ...pointOptions, series: [{ ...pointSeries[0], values: [{ x: 0 }] }] });
// @ts-expect-error explicit point series cannot contain null gaps
visualization.chart({ ...pointOptions, series: [{ ...pointSeries[0], values: [{ x: 0, y: null }] }] });
// @ts-expect-error chart mode requires either historySlots or xDomain
visualization.chart({ key: 'missing-domain', label: 'Missing domain', width: 100, height: 40,
  yDomain: [0, 1], series: [{ key: 'a', label: 'A', values: [.1], stroke: paint.solid('#FFFFFF') }] });
// @ts-expect-error series in accessibility metadata are read-only
accessibility.series.push({ key: 'x', label: 'X' });
void [node, badTick, badTickColor, pointChart];
