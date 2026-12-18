/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { color } from './paint.js';

// Authoring/transport budget, not the renderer's device-dependent stop capacity.
const MAX_STOPS = 256;
const SPREADS = new Set(['pad', 'repeat']);
const INTERPOLATIONS = new Set(['straight-srgb', 'premultiplied-srgb', 'premultiplied-linear-srgb']);
const BOX_TYPES = new Set(['panel', 'row', 'column', 'stack']);
const object = value => value !== null && typeof value === 'object';
const SHAPE_CONFLICTS = Object.freeze({
  fill: ['fill','startColor','endColor','topLeftColor','topRightColor','bottomRightColor','bottomLeftColor',
    'cTopLeft','cTopRight','cBottomRight','cBottomLeft','fillReactive'],
  stroke: ['stroke','strokeStartColor','strokeEndColor','strokeTopLeftColor','strokeTopRightColor',
    'strokeBottomRightColor','strokeBottomLeftColor','strokeReactive'],
});

function record(value, allowed, required, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const result = Object.create(null);
  for (const key of Reflect.ownKeys(value)) {
    const field = Object.getOwnPropertyDescriptor(value, key);
    if (!allowed.includes(key) || !field?.enumerable || !Object.hasOwn(field, 'value')) {
      throw new TypeError(`Invalid ${label} field: ${String(key)}.`);
    }
    const observed = value[key];
    // Native tracked snapshots wrap nested objects; validate their contents below.
    if ((!object(field.value) || !object(observed)) && !Object.is(observed, field.value)) {
      throw new TypeError(`Inconsistent ${label} field: ${key}.`);
    }
    result[key] = observed;
  }
  for (const key of required) if (!Object.hasOwn(result, key)) throw new TypeError(`Missing ${label} ${key}.`);
  return result;
}

function nativeFloat(value, label) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded) || (rounded === 0 && value !== 0)) {
    throw new TypeError(`${label} must be a representable finite native float.`);
  }
  return rounded || 0;
}

function stopPosition(value, kind, spread) {
  if (value === undefined || value === null) return null;
  if (typeof value !== 'object') return nativeFloat(value, 'Stop fraction');
  if (kind === 'conic' || spread !== 'pad') {
    throw new TypeError('Mixed stop positions require a non-repeating linear or radial gradient.');
  }
  const position = record(value, ['fraction','px'], ['fraction','px'], 'stop position');
  return Object.freeze({fraction:nativeFloat(position.fraction, 'Stop fraction'),
    px:nativeFloat(position.px, 'Stop logical length')});
}

function stops(input, kind, spread) {
  if (!Array.isArray(input) || input.length < 1 || input.length > MAX_STOPS ||
      Reflect.ownKeys(input).length !== input.length + 1) throw new TypeError('Expected a bounded dense stop array.');
  const result = new Array(input.length);
  for (let i = 0; i < result.length; i++) {
    const d = Object.getOwnPropertyDescriptor(input, i);
    if (!d?.enumerable || !Object.hasOwn(d, 'value')) throw new TypeError(`Invalid gradient stop ${i}.`);
    const observed = input[i];
    if ((!object(d.value) || !object(observed)) && !Object.is(observed, d.value)) {
      throw new TypeError(`Inconsistent gradient stop ${i}.`);
    }
    const s = record(observed, ['color', 'at'], ['color'], 'gradient stop');
    result[i] = Object.freeze({color: color.normalize(s.color),
      at: stopPosition(s.at, kind, spread)});
  }
  // Match UiGradientStops: omitted endpoints become 0/1; explicit positions
  // are clamped monotonically in author order, not sorted. Check the resolved
  // range before publishing; the native constructor remains authoritative.
  // Length positions are resolved against the actual native domain basis. Never
  // predict their ordering using a nominal JS size. A zero-length mixed position
  // is equivalent to its fraction and can use the fixed-domain check below.
  if (result.some(stop => stop.at !== null && typeof stop.at === 'object' && stop.at.px !== 0)) {
    return Object.freeze(result);
  }
  const fraction = at => at !== null && typeof at === 'object' ? at.fraction : at;
  const first = fraction(result[0].at) ?? 0;
  let last = first;
  for (let i = 1; i < result.length; i++) {
    const p = fraction(result[i].at) ?? (i === result.length - 1 ? 1 : null);
    if (p !== null) last = Math.max(last, p);
  }
  const period = Math.fround(last - first);
  if (!Number.isFinite(period) || (spread === 'repeat' && !(period > 0))) {
    throw new RangeError('Gradient range is not representable; repeat needs a positive period.');
  }
  return Object.freeze(result);
}

function descriptor(kind, input, options = {}) {
  const domainFields = kind === 'linear' ? ['angle', 'offset'] : kind === 'radial'
    ? ['centerX', 'centerY', 'radiusX', 'radiusY'] : ['centerX', 'centerY', 'angle'];
  const o = record(options, [...domainFields, 'spread', 'interpolation'], [], 'gradient options');
  const spread = o.spread === undefined ? 'pad' : o.spread;
  const interpolation = o.interpolation === undefined ? 'premultiplied-srgb' : o.interpolation;
  if (!SPREADS.has(spread) || !INTERPOLATIONS.has(interpolation)) throw new TypeError('Unsupported gradient sampling policy.');
  const f = (name, fallback) => nativeFloat(o[name] === undefined ? fallback : o[name], name);
  const domain = kind === 'linear' ? {angle:f('angle',90), offset:f('offset',0)} : kind === 'radial'
    ? {centerX:f('centerX',.5),centerY:f('centerY',.5),radiusX:f('radiusX',.5),radiusY:f('radiusY',.5)}
    : {centerX:f('centerX',.5),centerY:f('centerY',.5),angle:f('angle',0)};
  if (kind === 'radial' && (!(domain.radiusX > 0) || !(domain.radiusY > 0))) throw new RangeError('Radial radii must be positive.');
  return Object.freeze({kind, ...domain, spread, interpolation, stops:stops(input, kind, spread)});
}

function copyDescriptor(input) {
  const all = ['kind','angle','offset','centerX','centerY','radiusX','radiusY','spread','interpolation','stops'];
  const {kind, stops: values, ...options} = record(input, all, ['kind','stops','spread','interpolation'], 'gradient');
  if (kind !== 'linear' && kind !== 'radial' && kind !== 'conic') throw new TypeError('Unsupported gradient domain.');
  const required = kind === 'linear' ? ['angle','offset'] : kind === 'radial'
    ? ['centerX','centerY','radiusX','radiusY'] : ['centerX','centerY','angle'];
  // A compiled descriptor is not an options bag: explicit undefined must
  // not be silently replaced by constructor defaults when it is rebound.
  for (const key of [...required, 'spread', 'interpolation']) {
    if (!Object.hasOwn(options,key) || options[key] === undefined) throw new TypeError(`Missing gradient ${key}.`);
  }
  return descriptor(kind, values, options);
}

/** Compile a detached paint declaration for an explicitly owner-admitted native slot.
 * Use via ui.modify or component modifiers; no renderer resource is allocated here. */
function modifier(slot, value) {
  const compiled = copyDescriptor(value);
  return node => {
    const shape = slot === 'fill' || slot === 'stroke';
    if (shape ? node?.type !== 'shape' : !BOX_TYPES.has(node?.type)) {
      throw new TypeError(shape ? 'Gradient shape paint requires a shape node.' : 'Gradient box paint requires a box container.');
    }
    if (shape && SHAPE_CONFLICTS[slot].some(key => node.props[key] != null)) {
      throw new TypeError(`Conflicting shape ${slot} paint.`);
    }
    const meta = node.meta;
    if (meta == null || typeof meta !== 'object' || Array.isArray(meta)) throw new TypeError('Expected normalized node metadata.');
    if ((slot === 'fill' || slot === 'background') && Object.hasOwn(meta, 'overrides')) {
      throw new TypeError('Material and variable-stop fill require combined native paint admission.');
    }
    const existing = Object.hasOwn(meta, 'gradientPaint')
      ? record(meta.gradientPaint, shape ? ['fill','stroke'] : ['background','border'], [], 'gradient paint slots') : {};
    if (Object.hasOwn(existing, slot)) throw new TypeError(`Duplicate gradient paint slot: ${slot}.`);
    if (Object.hasOwn(node.props, 'backgroundPaint') || Object.hasOwn(node.props, 'borderPaint')) {
      throw new TypeError('Native paint slots are owner-only.');
    }
    return {...node, meta:{...meta, gradientPaint:Object.freeze({...existing,[slot]:compiled})}};
  };
}

/** Native gradient domain declarations. The owner must project the candidate before reconciliation. */
export const gradient = Object.freeze({
  linear: (values, options) => descriptor('linear', values, options),
  radial: (values, options) => descriptor('radial', values, options),
  conic: (values, options) => descriptor('conic', values, options),
  background: value => modifier('background', value),
  border: value => modifier('border', value),
  fill: value => modifier('fill', value),
  stroke: value => modifier('stroke', value),
});
