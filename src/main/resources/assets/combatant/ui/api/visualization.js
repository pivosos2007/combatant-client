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
const GAUGE_OPTIONS = new Set(['key', 'label', 'description', 'value', 'min', 'max', 'size', 'thickness',
  'track', 'fill']);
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
    if (!Object.is(observed, descriptor.value)) throw new TypeError(`Inconsistent ${label} entry at ${i}.`);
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
  const curve = o.curve === undefined ? 'linear' : o.curve;
  if (typeof curve !== 'string' || !CURVES.has(curve)) {
    throw new TypeError(`Unsupported sparkline curve: ${String(curve)}.`);
  }
  const stroke = fillPaint(o.stroke, 'Sparkline stroke');
  const strokeWidth = o.strokeWidth === undefined ? 1 : positiveExtent(o.strokeWidth, 'Sparkline strokeWidth');
  const lineCap = o.lineCap === undefined ? 'round' : o.lineCap;
  const lineJoin = o.lineJoin === undefined ? 'round' : o.lineJoin;
  if (typeof lineCap !== 'string' || !CAPS.has(lineCap)) {
    throw new TypeError(`Unsupported sparkline lineCap: ${String(lineCap)}.`);
  }
  if (typeof lineJoin !== 'string' || !JOINS.has(lineJoin)) {
    throw new TypeError(`Unsupported sparkline lineJoin: ${String(lineJoin)}.`);
  }
  let fill = null;
  let baselineValue;
  if (o.fill !== undefined) {
    fill = fillPaint(o.fill, 'Sparkline fill');
    baselineValue = o.baselineValue === undefined ? 0 : finite(o.baselineValue, 'Sparkline baselineValue');
    if (baselineValue < yDomain[0] || baselineValue > yDomain[1]) {
      throw new RangeError('Sparkline baselineValue must stay within yDomain.');
    }
  } else if (o.baselineValue !== undefined) {
    throw new TypeError('Sparkline baselineValue requires a fill paint.');
  }
  const paintProps = stroke.kind === 'solid'
    ? { stroke: stroke.color }
    : { strokeStartColor: stroke.start, strokeEndColor: stroke.end };
  const areaProps = fill === null ? {} : fill.kind === 'solid'
    ? { area: true, baselineValue, fill: fill.color }
    : { area: true, baselineValue, fillStartColor: fill.start, fillEndColor: fill.end };
  const path = ui.path({
    key: key + ':series',
    values,
    historySlots,
    curve,
    strokeWidth,
    strokeLinecap: lineCap,
    strokeLinejoin: lineJoin,
    ...paintProps,
    ...areaProps,
    interactive: false,
    pointerEvents: 'none',
  });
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
export const visualization = Object.freeze({ sparkline, gauge });
