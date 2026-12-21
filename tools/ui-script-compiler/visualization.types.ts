/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, type UiNode, type UiVectorNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { paint, type UiFillPaint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import { progress } from '../../src/main/resources/assets/combatant/ui/api/progress.js';
import { visualization, type UiGaugeOptions, type UiPathFillPaint, type UiSparklineOptions }
  from '../../src/main/resources/assets/combatant/ui/api/visualization.js';

const readings: readonly number[] = [1, 2, 3];
const options: UiSparklineOptions = {
  key: 'cpu',
  label: 'CPU load',
  description: 'Recent CPU load samples.',
  width: 120,
  height: 32,
  values: readings,
  historySlots: 60,
  yDomain: [0, 100],
  curve: 'spline',
  stroke: paint.linear('#00000000', '#FF3399FF'),
  strokeWidth: 1.5,
  fill: paint.solid('#223399FF'),
  baselineValue: 0,
  lineCap: 'round',
  lineJoin: 'bevel',
};
const spark: UiVectorNode = visualization.sparkline(options);
const gaugeOptions: UiGaugeOptions = { key: 'load', label: 'Load', value: 42, min: 0, max: 100,
  size: 48, thickness: 6, track: '#FF334455', fill: '#FF3399FF' };
const meter: UiNode = visualization.gauge(gaugeOptions);
const radial: UiNode = progress.radial({ key: 'raw', size: 48, thickness: 6, fraction: .5,
  track: '#FF334455', fill: '#FF3399FF' });
const solid: UiPathFillPaint = paint.solid('#FF3399FF');
const node: UiNode = ui.panel({ key: 'host' }, spark, meter, radial);

// @ts-expect-error unknown curve names are not part of the native path contract
visualization.sparkline({ ...options, curve: 'step' });
// @ts-expect-error a short text alternative is required for the non-text graphic
visualization.sparkline({ key: 'missing-label', width: 10, height: 10, values: readings, historySlots: 2,
  yDomain: [0, 1], stroke: solid });
// @ts-expect-error null gap markers are rejected, not silently bridged
visualization.sparkline({ ...options, values: [1, null, 3] });
// @ts-expect-error sparse or nonnumeric series entries are rejected
visualization.sparkline({ ...options, values: ['1', '2'] });
const mutableDomain: number[] = [0, 100];
// @ts-expect-error yDomain must be an exact finite ascending pair, not an arbitrary array
visualization.sparkline({ ...options, yDomain: mutableDomain });
// @ts-expect-error a domain tuple requires two bounds
visualization.sparkline({ ...options, yDomain: [0] });
// @ts-expect-error corner fill is a box paint fragment and is not representable by native path paint
const cornerStroke: UiPathFillPaint = paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff');
// @ts-expect-error paint.corners returns UiCornerFill, which is not path-progress paint
visualization.sparkline({ ...options, stroke: paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff') });
const boxFill: UiFillPaint = paint.corners('#ffffff', '#ffffff', '#ffffff', '#ffffff');
// @ts-expect-error UiFillPaint also admits corner paint, which path authoring rejects at runtime
visualization.sparkline({ ...options, fill: boxFill });
// @ts-expect-error baselineValue is a data-space number
visualization.sparkline({ ...options, baselineValue: '0' });
// @ts-expect-error unknown visualization options must not be silently forwarded
visualization.sparkline({ ...options, axes: [] });
// @ts-expect-error no interactive action may be attached to a passive sparkline
visualization.sparkline({ ...options, onClick: 'activate' });
// @ts-expect-error the typed options snapshot is read-only
options.values = [];
// @ts-expect-error gauge is determinate; use progress.radial for indeterminate progress
visualization.gauge({ ...gaugeOptions, value: null });
// @ts-expect-error gauge does not accept indeterminate sample arcs
visualization.gauge({ ...gaugeOptions, sample: { startAngle: 0, sweepAngle: 90 } });
// @ts-expect-error gauge paint is a resolved color, not a numeric handle
visualization.gauge({ ...gaugeOptions, track: 0 });
// @ts-expect-error a gauge requires an accessible name
visualization.gauge({ key: 'bad', value: 1, size: 48, thickness: 6, track: '#FF334455', fill: '#FF3399FF' });
void [node, cornerStroke];
