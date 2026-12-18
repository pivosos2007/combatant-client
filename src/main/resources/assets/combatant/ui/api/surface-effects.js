/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, hasNestedComponentType } from './ui.js';

const KEY = /^[A-Za-z0-9_.-]{1,128}(?![\s\S])/;

/** A semantic boundary for a host-authorized A3 effect policy. No new layout primitive,
 * effect chain, shader transport, or GPU allocation is authored in JS. */
function define(defaults, present) {
  if (typeof present !== 'function') throw new TypeError('Surface effect presentation must be a function.');
  if (defaults != null && Object.hasOwn(defaults, 'key')) {
    throw new TypeError('Surface effect key must be supplied by the caller.');
  }
  return ui.component('SurfaceEffect', defaults, (props, scope) => {
    if (!KEY.test(scope.localKey)) throw new TypeError('Invalid surface effect key.');
    const node = present(props, scope);
    if (hasNestedComponentType(node, scope.key, 'SurfaceEffect')) {
      throw new TypeError('Nested surface scopes require distinct native roots.');
    }
    return node;
  });
}

const SOURCE_ROLES = Object.freeze(['BACKGROUND', 'CONTENT', 'BORDER', 'DECORATION']);
const MAX_STEPS = 64;

/** Read only own enumerable data, observing through the tracked snapshot. */
function data(record, key) {
  const d = Object.getOwnPropertyDescriptor(record, key);
  if (!d || !d.enumerable || !Object.hasOwn(d, 'value')) throw new TypeError(`Invalid source effect field: ${String(key)}`);
  const value = record[key];
  const object = v => v !== null && typeof v === 'object';
  if (!(object(value) && object(d.value)) && !Object.is(value, d.value)) {
    throw new TypeError(`Inconsistent source effect field: ${String(key)}`);
  }
  return value;
}

function keys(value) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError('Expected source effect record.');
  }
  return Reflect.ownKeys(value);
}

function fields(value, names) {
  const actual = keys(value);
  if (actual.length !== names.length || actual.some(key => !names.includes(key))) {
    throw new TypeError('Unexpected source effect fields.');
  }
  return names.map(key => data(value, key));
}

/** Reject overflow, nonzero underflow and out-of-range values before binary32 rounding. */
function scalar(value, min = -Infinity, max = Infinity) {
  const n = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(n) || value < min || value > max || (n === 0 && value !== 0)) {
    throw new RangeError('Source effect value outside native range.');
  }
  return n || 0;
}

const fraction = value => scalar(value, 0, 1);
const factor = value => scalar(value, 0, 2);

/** Display RGB only. An alpha byte would silently conflict with independent coverage. */
function rgb(value) {
  if (typeof value === 'string' && /^#[0-9a-fA-F]{6}$/.test(value) && value.length === 7) {
    return Number.parseInt(value.slice(1), 16);
  }
  if (!Number.isInteger(value) || value < 0 || value > 0xffffff) throw new RangeError('Expected #RRGGBB or packed RGB.');
  return value || 0;
}

function boolean(value) {
  if (typeof value !== 'boolean') throw new TypeError('Expected source effect boolean.');
  return value;
}

const mix = (color, strength = 1) => Object.freeze({ kind: 'mix', rgb: rgb(color), strength: fraction(strength) });
const opacity = multiplier => Object.freeze({ kind: 'opacity', multiplier: fraction(multiplier) });
const saturation = value => Object.freeze({ kind: 'saturation', factor: factor(value) });
const brightness = value => Object.freeze({ kind: 'brightness', factor: factor(value) });
const contrast = value => Object.freeze({ kind: 'contrast', factor: factor(value) });
const invert = (strength = 1) => Object.freeze({ kind: 'invert', strength: fraction(strength) });
const duotone = (shadow, highlight, strength = 1) => Object.freeze({ kind: 'duotone', shadowRgb: rgb(shadow),
  highlightRgb: rgb(highlight), strength: fraction(strength) });
const solarize = (threshold, softness = 0, strength = 1) => Object.freeze({ kind: 'solarize', threshold: fraction(threshold),
  softness: fraction(softness), strength: fraction(strength) });
const mask = (inverted = false) => Object.freeze({ kind: 'mask', inverted: boolean(inverted) });

/** Revalidate detached response records, including required fields that may not be undefined. */
function response(value) {
  keys(value);
  switch (data(value, 'kind')) {
    case 'mix': { const [, c, s] = fields(value, ['kind', 'rgb', 'strength']); return mix(rgb(c), fraction(s)); }
    case 'opacity': return opacity(fields(value, ['kind', 'multiplier'])[1]);
    case 'saturation': return saturation(fields(value, ['kind', 'factor'])[1]);
    case 'brightness': return brightness(fields(value, ['kind', 'factor'])[1]);
    case 'contrast': return contrast(fields(value, ['kind', 'factor'])[1]);
    case 'invert': return invert(fraction(fields(value, ['kind', 'strength'])[1]));
    case 'duotone': { const [, a, b, s] = fields(value, ['kind', 'shadowRgb', 'highlightRgb', 'strength']);
      return duotone(rgb(a), rgb(b), fraction(s)); }
    case 'solarize': { const [, t, w, s] = fields(value, ['kind', 'threshold', 'softness', 'strength']);
      return solarize(fraction(t), fraction(w), fraction(s)); }
    case 'mask': return mask(boolean(fields(value, ['kind', 'inverted'])[1]));
    default: throw new TypeError('Unsupported source effect operation.');
  }
}

/** Shared linear coverage field in the coordinate space selected by the native owner. */
function linear(x0, y0, x1, y1, from = 0, to = 1, curve = 'LINEAR') {
  const a = scalar(x0), b = scalar(y0), c = scalar(x1), d = scalar(y1);
  const extent = Math.fround(Math.hypot(Math.fround(c - a), Math.fround(d - b)));
  if (!Number.isFinite(extent) || extent <= 0) throw new RangeError('Invalid native linear field extent.');
  if (curve !== 'LINEAR' && curve !== 'SMOOTH') throw new TypeError('Unsupported source field curve.');
  return Object.freeze({ x0: a, y0: b, x1: c, y1: d, from: fraction(from), to: fraction(to), curve });
}

/** Reads a dense bounded response list without silently dropping extra fields. */
function chain(value, remaining) {
  if (!Array.isArray(value) || !Number.isSafeInteger(value.length) || value.length > remaining ||
      Reflect.ownKeys(value).length !== value.length + 1 ||
      Object.getOwnPropertyDescriptor(value, 'length')?.value !== value.length) {
    throw new TypeError('Expected bounded dense source response list.');
  }
  const result = [];
  for (let i = 0; i < value.length; i++) result.push(response(data(value, String(i))));
  return Object.freeze(result);
}

/** Compile a detached policy value, not a mounted effect. The native owner decides
 * which roles/operations, inheritance and coordinate space are admitted. A null
 * field means full coverage. Empty role chains explicitly select native NONE. */
function scope(roles, field = null) {
  const names = keys(roles);
  if (!names.length || names.some(name => !SOURCE_ROLES.includes(name))) throw new TypeError('Invalid source effect roles.');
  let remaining = MAX_STEPS;
  const entries = [];
  for (const role of names) {
    const steps = chain(data(roles, role), remaining);
    remaining -= steps.length;
    entries.push([role, steps]);
  }
  let shared = null;
  if (field !== null) {
    const [x0, y0, x1, y1, from, to, curve] = fields(field, ['x0', 'y0', 'x1', 'y1', 'from', 'to', 'curve']);
    if (curve !== 'LINEAR' && curve !== 'SMOOTH') throw new TypeError('Unsupported source field curve.');
    shared = linear(x0, y0, x1, y1, fraction(from), fraction(to), curve);
  }
  return Object.freeze({ roles: Object.freeze(Object.fromEntries(entries)), field: shared });
}

/** Source-only authoring; no framebuffer blend, isolation, filter pass or shader handle. */
const source = Object.freeze({ mix, opacity, saturation, brightness, contrast, invert, duotone, solarize, mask, linear, scope });

export const surfaceEffects = Object.freeze({ define, source });
