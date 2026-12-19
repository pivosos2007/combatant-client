/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, validateOwnedDecoration } from './control.js';
import { color } from './paint.js';
import { progress } from './progress.js';

const MAX_POINTS = 2048;
const CURVES = new Set(['linear', 'spline', 'smooth']);
const CAPS = new Set(['butt', 'round', 'square']);
const JOINS = new Set(['miter', 'round', 'bevel']);
const SPARK_OPTIONS = new Set(['key', 'label', 'description', 'width', 'height', 'values', 'historySlots',
  'yDomain', 'curve', 'stroke', 'strokeWidth', 'fill', 'baselineValue', 'lineCap', 'lineJoin']);
const CHART_OPTIONS = new Set(['key', 'label', 'description', 'width', 'height', 'historySlots', 'xDomain',
  'yDomain', 'series', 'xTicks', 'yTicks', 'gridColor', 'labelColor', 'tickLabelSize']);
const SERIES_OPTIONS = new Set(['key', 'label', 'values', 'curve', 'stroke', 'strokeWidth', 'fill',
  'baselineValue', 'lineCap', 'lineJoin']);
const POINT_OPTIONS = new Set(['x', 'y']);
const TICK_OPTIONS = new Set(['value', 'label', 'color']);
const GAUGE_OPTIONS = new Set(['key', 'label', 'description', 'value', 'min', 'max', 'size', 'thickness',
  'track', 'fill']);
const MAX_SERIES = 8;
const MAX_TICKS = 32;
const DEFAULT_GRID_COLOR = '#66FFFFFF';
const DEFAULT_LABEL_COLOR = '#FFE6E6E6';
const SOLID_PAINT = ['fill'];
const LINEAR_PAINT = ['startColor', 'endColor', 'angle', 'offset'];
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

function record(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value) ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  return value;
}

function optionFields(value, allowed, label) {
  record(value, label);
  const result = Object.create(null);
  for (const key of Reflect.ownKeys(value)) {
    const descriptor = Object.getOwnPropertyDescriptor(value, key);
    if (typeof key !== 'string' || !allowed.has(key) || !descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`Unknown or invalid ${label} field: ${String(key)}.`);
    }
    const observed = value[key];
    if ((descriptor.value === null || typeof descriptor.value !== 'object' ||
        observed === null || typeof observed !== 'object') && !Object.is(observed, descriptor.value)) {
      throw new TypeError(`Inconsistent ${label} field: ${key}.`);
    }
    result[key] = observed;
  }
  return result;
}

function text(value, label) {
  if (typeof value !== 'string' || !value.trim()) throw new TypeError(`${label} must be a nonblank string.`);
  return value;
}

function finite(value, label) {
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    throw new TypeError(`${label} must be a finite number.`);
  }
  return value;
}

function positiveExtent(value, label) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded) || !(rounded > 0)) {
    throw new RangeError(`${label} must be a positive finite native float.`);
  }
  return rounded;
}

function integer(value, label, min, max) {
  if (!Number.isInteger(value) || value < min || value > max) {
    throw new RangeError(`${label} must be an integer in [${min}, ${max}].`);
  }
  return value;
}

function denseArray(value, label) {
  if (!Array.isArray(value)) {
    throw new TypeError(`${label} must be an array.`);
  }
  const length = value.length;
  if (!Number.isSafeInteger(length) || Object.getOwnPropertyDescriptor(value, 'length')?.value !== length ||
      Reflect.ownKeys(value).length !== length + 1) {
    throw new TypeError(`${label} must contain only dense indexed data fields.`);
  }
  const result = [];
  for (let i = 0; i < length; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(value, String(i));
    if (!descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`${label} entry ${i} is missing; series gaps are not supported by the native path primitive.`);
    }
    const observed = value[i];
    if ((descriptor.value === null || typeof descriptor.value !== 'object' ||
        observed === null || typeof observed !== 'object') && !Object.is(observed, descriptor.value)) {
      throw new TypeError(`Inconsistent ${label} entry at ${i}.`);
    }
    result.push(observed);
  }
  return result;
}

function series(value, label) {
  const items = denseArray(value, label);
  if (items.length > MAX_POINTS) {
    throw new RangeError(`${label} exceeds the native ${MAX_POINTS}-point limit.`);
  }
  const values = new Array(items.length);
  for (let i = 0; i < items.length; i++) {
    const value = items[i];
    if (typeof value !== 'number' || !Number.isFinite(value)) {
      throw new TypeError(`${label} entry ${i} must be a finite number; series gaps are not supported by the native path primitive.`);
    }
    values[i] = value;
  }
  return Object.freeze(values);
}

function domain(value, label) {
  const pair = denseArray(value, label);
  if (pair.length !== 2) throw new TypeError(`${label} must contain exactly two finite numbers.`);
  const min = finite(pair[0], `${label} minimum`);
  const max = finite(pair[1], `${label} maximum`);
  if (!(max > min)) throw new RangeError(`${label} maximum must be greater than its minimum.`);
  return Object.freeze([min, max]);
}

function pointSeries(value, label) {
  const entries = denseArray(value, label);
  if (entries.length > MAX_POINTS) {
    throw new RangeError(`${label} exceeds the native ${MAX_POINTS}-point limit.`);
  }
  const points = new Array(entries.length);
  for (let i = 0; i < entries.length; i++) {
    const point = optionFields(entries[i], POINT_OPTIONS, `${label} point ${i}`);
    points[i] = Object.freeze({
      x: finite(point.x, `${label} point ${i} x`),
      y: finite(point.y, `${label} point ${i} y`),
    });
  }
  return Object.freeze(points);
}

function fillPaint(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value) ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a paint.solid or paint.linear record.`);
  }
  const keys = Reflect.ownKeys(value);
  let fields;
  if (keys.length === 1 && keys[0] === 'fill') fields = SOLID_PAINT;
  else if (keys.length === 4 && LINEAR_PAINT.every(key => keys.includes(key))) fields = LINEAR_PAINT;
  else throw new TypeError(`${label} must be paint.solid or paint.linear; native paths do not support corner paint.`);
  const descriptors = Object.getOwnPropertyDescriptors(value);
  const parts = Object.create(null);
  for (const key of fields) {
    const descriptor = descriptors[key];
    if (!descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`Invalid ${label} field: ${key}.`);
    }
    const observed = value[key];
    if (!Object.is(observed, descriptor.value)) throw new TypeError(`Inconsistent ${label} field: ${key}.`);
    parts[key] = observed;
  }
  if (fields === SOLID_PAINT) {
    return Object.freeze({ kind: 'solid', color: color.normalize(parts.fill, `${label} fill`) });
  }
  const start = color.normalize(parts.startColor, `${label} start color`);
  const end = color.normalize(parts.endColor, `${label} end color`);
  const angle = typeof parts.angle === 'number' ? Math.fround(parts.angle) : NaN;
  const offset = typeof parts.offset === 'number' ? Math.fround(parts.offset) : NaN;
  if (!Number.isFinite(angle) || !Number.isFinite(offset)) {
    throw new TypeError(`${label} gradient angle and offset must be finite native floats.`);
  }
  if (offset !== 0) {
    throw new RangeError(`${label} gradient offset must be zero; native path gradients follow path progress.`);
  }
  if (angle !== 90) {
    throw new TypeError(`${label} gradient angle must be 90; native path gradients follow path progress.`);
  }
  return Object.freeze({ kind: 'linear', start, end });
}

function passive(node) {
  const result = control.decoration(node);
  return guardComponentRoot(result, validateOwnedDecoration, undefined);
}

function accessibility(role, label, description, extra = undefined) {
  return Object.freeze({ role, label, ...(description === undefined ? {} : { description }), ...(extra ?? {}) });
}

function pathProps(pathKey, source, values, historySlots, yDomain, label) {
  const curve = source.curve === undefined ? 'linear' : source.curve;
  if (typeof curve !== 'string' || !CURVES.has(curve)) {
    throw new TypeError(`Unsupported ${label} curve: ${String(curve)}.`);
  }
  const stroke = fillPaint(source.stroke, `${label} stroke`);
  const strokeWidth = source.strokeWidth === undefined ? 1 : positiveExtent(source.strokeWidth, `${label} strokeWidth`);
  const lineCap = source.lineCap === undefined ? 'round' : source.lineCap;
  const lineJoin = source.lineJoin === undefined ? 'round' : source.lineJoin;
  if (typeof lineCap !== 'string' || !CAPS.has(lineCap)) {
    throw new TypeError(`Unsupported ${label} lineCap: ${String(lineCap)}.`);
  }
  if (typeof lineJoin !== 'string' || !JOINS.has(lineJoin)) {
    throw new TypeError(`Unsupported ${label} lineJoin: ${String(lineJoin)}.`);
  }
  let fill = null;
  let baselineValue;
  if (source.fill !== undefined) {
    fill = fillPaint(source.fill, `${label} fill`);
    baselineValue = source.baselineValue === undefined ? 0 : finite(source.baselineValue, `${label} baselineValue`);
    if (baselineValue < yDomain[0] || baselineValue > yDomain[1]) {
      throw new RangeError(`${label} baselineValue must stay within yDomain.`);
    }
  } else if (source.baselineValue !== undefined) {
    throw new TypeError(`${label} baselineValue requires a fill paint.`);
  }
  const paintProps = stroke.kind === 'solid'
    ? { stroke: stroke.color }
    : { strokeStartColor: stroke.start, strokeEndColor: stroke.end };
  const areaProps = fill === null ? {} : fill.kind === 'solid'
    ? { area: true, baselineValue, fill: fill.color }
    : { area: true, baselineValue, fillStartColor: fill.start, fillEndColor: fill.end };
  const props = {
    key: pathKey,
    values,
    curve,
    strokeWidth,
    strokeLinecap: lineCap,
    strokeLinejoin: lineJoin,
    ...paintProps,
    ...areaProps,
    interactive: false,
    pointerEvents: 'none',
  };
  if (historySlots !== undefined) props.historySlots = historySlots;
  return props;
}

function tickList(value, label, bounds) {
  if (value === undefined) return [];
  const entries = denseArray(value, label);
  if (entries.length > MAX_TICKS) throw new RangeError(`${label} exceeds ${MAX_TICKS} entries.`);
  const seen = new Set();
  const result = [];
  for (let i = 0; i < entries.length; i++) {
    const tick = optionFields(entries[i], TICK_OPTIONS, `${label} ${i}`);
    const tickValue = finite(tick.value, `${label} ${i} value`);
    if (tickValue < bounds[0] || tickValue > bounds[1]) {
      throw new RangeError(`${label} ${i} value must stay within the chart domain.`);
    }
    if (seen.has(tickValue)) throw new RangeError(`Duplicate ${label} value: ${tickValue}.`);
    seen.add(tickValue);
    const tickLabel = tick.label === undefined ? undefined : text(tick.label, `${label} ${i} label`);
    const tickColor = tick.color === undefined ? undefined : color.normalize(tick.color, `${label} ${i} color`);
    result.push({ value: tickValue, label: tickLabel, color: tickColor });
  }
  return result;
}

/**
 * Single-series passive sparkline lowered to one native plot and path. Data values,
 * history slots, domains, curves and path paint stay native; no geometry is computed here.
 * Empty and single-value series remain valid empty native paths. Gaps are rejected because
 * the native path has no subpath/MOVETO contract. Values outside yDomain remain subject to
 * native viewport clipping.
 */
function sparkline(options) {
  const o = optionFields(options, SPARK_OPTIONS, 'Sparkline options');
  const key = text(o.key, 'Sparkline key');
  const label = text(o.label, 'Sparkline label');
  const description = o.description === undefined ? undefined : text(o.description, 'Sparkline description');
  const width = positiveExtent(o.width, 'Sparkline width');
  const height = positiveExtent(o.height, 'Sparkline height');
  const values = series(o.values, 'Sparkline values');
  const historySlots = integer(o.historySlots, 'Sparkline historySlots', 1, MAX_POINTS);
  if (historySlots < values.length) {
    throw new RangeError('Sparkline historySlots cannot be smaller than the values length.');
  }
  const yDomain = domain(o.yDomain, 'Sparkline yDomain');
  const path = ui.path(pathProps(key + ':series', o, values, historySlots, yDomain, 'Sparkline'));
  const plot = ui.plot({
    key,
    style: { width, height },
    xDomain: [0, Math.max(1, historySlots - 1)],
    yDomain,
    meta: Object.freeze({ accessibility: accessibility('img', label, description) }),
    interactive: false,
    pointerEvents: 'none',
  }, path);
  return passive(plot);
}

/**
 * Multi-series passive chart over one native plot. Series are separate native paths sharing
 * explicit history slots and yDomain. Optional ticks are caller-supplied data-space values;
 * this function generates no scales, tick math or measured layout. Tick gridlines and labels
 * use native path/text vector coordinates, and label anchors are resolved by native text layout.
 */
function chart(options) {
  const o = optionFields(options, CHART_OPTIONS, 'Chart options');
  const key = text(o.key, 'Chart key');
  const label = text(o.label, 'Chart label');
  const description = o.description === undefined ? undefined : text(o.description, 'Chart description');
  const width = positiveExtent(o.width, 'Chart width');
  const height = positiveExtent(o.height, 'Chart height');
  const explicitX = own(o, 'xDomain');
  const slotMode = own(o, 'historySlots');
  if (explicitX === slotMode) {
    throw new TypeError('Chart requires exactly one of historySlots or xDomain.');
  }
  const historySlots = slotMode ? integer(o.historySlots, 'Chart historySlots', 1, MAX_POINTS) : undefined;
  const yDomain = domain(o.yDomain, 'Chart yDomain');
  const xDomain = explicitX ? domain(o.xDomain, 'Chart xDomain')
    : Object.freeze([0, Math.max(1, historySlots - 1)]);
  const entries = denseArray(o.series, 'Chart series');
  if (entries.length < 1 || entries.length > MAX_SERIES) {
    throw new RangeError(`Chart requires 1..${MAX_SERIES} series.`);
  }
  const seriesKeys = new Set();
  const seriesNodes = [];
  const accessibilitySeries = [];
  for (let i = 0; i < entries.length; i++) {
    const seriesOptions = optionFields(entries[i], SERIES_OPTIONS, `Chart series ${i}`);
    const seriesKey = text(seriesOptions.key, `Chart series ${i} key`);
    if (seriesKeys.has(seriesKey)) throw new RangeError(`Duplicate chart series key: ${seriesKey}.`);
    seriesKeys.add(seriesKey);
    const seriesLabel = text(seriesOptions.label, `Chart series ${i} label`);
    const values = explicitX ? pointSeries(seriesOptions.values, `Chart series ${i} values`)
      : series(seriesOptions.values, `Chart series ${i} values`);
    if (!explicitX && values.length > historySlots) {
      throw new RangeError(`Chart series ${i} historySlots cannot be smaller than the values length.`);
    }
    seriesNodes.push(ui.path(pathProps(`${key}:series:${seriesKey}`, seriesOptions, values, historySlots,
      yDomain, `Chart series ${i}`)));
    accessibilitySeries.push(Object.freeze({ key: seriesKey, label: seriesLabel }));
  }
  const gridColor = o.gridColor === undefined ? DEFAULT_GRID_COLOR : color.normalize(o.gridColor, 'Chart gridColor');
  const labelColor = o.labelColor === undefined ? DEFAULT_LABEL_COLOR : color.normalize(o.labelColor, 'Chart labelColor');
  const tickLabelSize = o.tickLabelSize === undefined ? 9 : positiveExtent(o.tickLabelSize, 'Chart tickLabelSize');
  const yTicks = tickList(o.yTicks, 'Chart yTicks', yDomain);
  const xTicks = tickList(o.xTicks, 'Chart xTicks', xDomain);
  const gridlines = [];
  for (let i = 0; i < yTicks.length; i++) {
    const tick = yTicks[i];
    gridlines.push(ui.line({
      key: `${key}:tick:y:${i}`,
      x1: xDomain[0], y1: tick.value, x2: xDomain[1], y2: tick.value,
      coordinateSpace: 'viewBox', stroke: tick.color ?? gridColor, strokeWidth: 1,
      interactive: false, pointerEvents: 'none',
    }));
  }
  for (let i = 0; i < xTicks.length; i++) {
    const tick = xTicks[i];
    gridlines.push(ui.line({
      key: `${key}:tick:x:${i}`,
      x1: tick.value, y1: yDomain[0], x2: tick.value, y2: yDomain[1],
      coordinateSpace: 'viewBox', stroke: tick.color ?? gridColor, strokeWidth: 1,
      interactive: false, pointerEvents: 'none',
    }));
  }
  const labels = [];
  const tickStyle = Object.freeze({ color: labelColor, fontSize: tickLabelSize });
  for (let i = 0; i < yTicks.length; i++) {
    const tick = yTicks[i];
    if (tick.label === undefined) continue;
    labels.push(ui.text({
      key: `${key}:tick:y:${i}:label`, text: tick.label,
      vectorX: xDomain[0], vectorY: tick.value, textAnchor: 'start', verticalAnchor: 'middle',
      style: tickStyle, interactive: false, pointerEvents: 'none',
    }));
  }
  for (let i = 0; i < xTicks.length; i++) {
    const tick = xTicks[i];
    if (tick.label === undefined) continue;
    labels.push(ui.text({
      key: `${key}:tick:x:${i}:label`, text: tick.label,
      vectorX: tick.value, vectorY: yDomain[0], textAnchor: 'middle', verticalAnchor: 'bottom',
      style: tickStyle, interactive: false, pointerEvents: 'none',
    }));
  }
  const plot = ui.plot({
    key,
    style: { width, height },
    xDomain,
    yDomain,
    meta: Object.freeze({ accessibility: accessibility('img', label, description,
      { series: Object.freeze(accessibilitySeries) }) }),
    interactive: false,
    pointerEvents: 'none',
  }, ...gridlines, ...seriesNodes, ...labels);
  return passive(plot);
}

/**
 * Passive determinate scalar meter on the existing native radial progress primitive.
 * Uses progress.project for clipping and normalized fractions; null/indeterminate values
 * belong to progress.radial instead. Accessibility metadata records the clipped meter value.
 */
function gauge(options) {
  const o = optionFields(options, GAUGE_OPTIONS, 'Gauge options');
  const key = text(o.key, 'Gauge key');
  const label = text(o.label, 'Gauge label');
  const description = o.description === undefined ? undefined : text(o.description, 'Gauge description');
  const value = finite(o.value, 'Gauge value');
  const min = o.min === undefined ? 0 : finite(o.min, 'Gauge min');
  const max = o.max === undefined ? 100 : finite(o.max, 'Gauge max');
  if (!(max > min)) throw new RangeError('Gauge max must be greater than min.');
  const projection = progress.project(value, min, max);
  const radial = progress.radial({
    key,
    size: o.size,
    thickness: o.thickness,
    fraction: projection.fraction,
    track: o.track,
    fill: o.fill,
  });
  const meta = accessibility('meter', label, description, { value: projection.value, min, max });
  return ui.modify(radial, node => ({ ...node, meta: Object.freeze({ ...node.meta, accessibility: meta }) }));
}

/** Passive visualization authoring over existing native plot, path, progress and paint records. */
export const visualization = Object.freeze({ sparkline, chart, gauge });
