/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { layout } from './layout.js';
import { normalizeLayoutExtent } from './ui.js';

const VALUES = new WeakMap();
const LENGTH_FIELDS = new Set(['width', 'height', 'minWidth', 'maxWidth', 'minHeight', 'maxHeight', 'flexBasis']);
const FLOAT_MAX = 3.4028234663852886e38;

function finite(value, label) {
  if (typeof value !== 'number' || !Number.isFinite(value)) throw new TypeError(`${label} must be finite.`);
  return value === 0 ? 0 : value;
}

/** Store a folded quantity, not a mutable expression tree or a native capability. */
function quantity(unit, value) {
  const result = Object.freeze({ unit, value: finite(value, 'Dimension value') });
  VALUES.set(result, result);
  return result;
}

function read(value) {
  const entry = VALUES.get(value);
  if (entry === undefined) throw new TypeError('Expected a dimension from this module.');
  return entry;
}

function same(a, b) {
  if (a.unit !== b.unit) throw new TypeError('Dimension arithmetic requires matching units; mixed units need native resolution.');
}

function pair(a, b, operation) {
  a = read(a); b = read(b); same(a, b);
  return quantity(a.unit, operation(a.value, b.value));
}

function multiply(a, b) {
  const result = a * b;
  if (result === 0 && a !== 0 && b !== 0) throw new RangeError('Dimension arithmetic underflow.');
  return result;
}

function scale(value, factor) {
  const a = read(value);
  return quantity(a.unit, multiply(a.value, finite(factor, 'Dimension factor')));
}

function clamp(value, lower, upper) {
  const a = read(value), lo = read(lower), hi = read(upper);
  same(a, lo); same(a, hi);
  if (lo.value > hi.value) throw new RangeError('Dimension clamp minimum exceeds maximum.');
  return quantity(a.unit, Math.min(hi.value, Math.max(lo.value, a.value)));
}

function lerp(from, to, progress) {
  const a = read(from), b = read(to);
  same(a, b);
  const t = finite(progress, 'Dimension interpolation progress');
  if (t < 0 || t > 1) throw new RangeError('Dimension interpolation progress must be in [0, 1].');
  if (t === 0) return a;
  if (t === 1) return b;
  // Avoid overflow in (b - a) for opposite signed finite endpoints.
  return quantity(a.unit, a.value * (1 - t) + b.value * t);
}

/** Validate at the native destination, not at every signed intermediate step. */
function nativeValue(value, unit, positive = false) {
  const scaled = unit === 'percent' ? value / 100 : value;
  const rounded = Math.fround(scaled);
  if (value < 0 || (positive && value === 0) || !Number.isFinite(rounded) ||
      scaled > FLOAT_MAX || (value !== 0 && rounded === 0)) {
    throw new RangeError('Dimension cannot be represented by the native destination.');
  }
  return value;
}

/** Expand the shortest decimal representation to the native unsigned percent grammar.
 * Validated native values bound the expansion; no locale or precision formatting. */
function decimal(value) {
  const text = String(value);
  if (!text.includes('e')) return text;
  const [mantissa, exponent] = text.split('e');
  const [integer, fraction = ''] = mantissa.split('.');
  const digits = integer + fraction;
  const position = integer.length + Number(exponent);
  if (position <= 0) return '0.' + '0'.repeat(-position) + digits;
  if (position >= digits.length) return digits + '0'.repeat(position - digits.length);
  return digits.slice(0, position) + '.' + digits.slice(position);
}

/** Lower a logical or relative length. Percent remains relative until native layout. */
function extent(expression) {
  const { unit, value } = read(expression);
  if (unit !== 'dp' && unit !== 'percent') throw new TypeError('Grid fractional weight is not a frame extent.');
  nativeValue(value, unit);
  return normalizeLayoutExtent('width', unit === 'dp' ? value : decimal(value) + '%');
}

/** Lower fixed logical or free-space weight tracks through the existing Grid grammar. */
function track(expression) {
  const { unit, value } = read(expression);
  if (unit === 'dp') return layout.track.fixed(nativeValue(value, unit));
  if (unit === 'fr') return layout.track.fr(nativeValue(value, unit, true));
  throw new TypeError('Percent is not an admitted Grid track.');
}

/** Lower only dimensional frame fields and delegate bounds/ratio/flex validation
 * and root preservation to layout.frame. The returned modifier retains no quantities. */
function frame(constraints) {
  if (constraints === null || typeof constraints !== 'object' ||
      (Object.getPrototypeOf(constraints) !== Object.prototype && Object.getPrototypeOf(constraints) !== null)) {
    throw new TypeError('Dimension frame requires a plain record.');
  }
  const lowered = Object.create(null);
  for (const key of Reflect.ownKeys(constraints)) {
    const descriptor = Object.getOwnPropertyDescriptor(constraints, key);
    if (typeof key !== 'string' || !descriptor?.enumerable || !Object.hasOwn(descriptor, 'value')) {
      throw new TypeError('Dimension frame requires enumerable string data fields.');
    }
    const value = constraints[key];
    // Read through tracked props after checking data-field descriptors.
    if ((descriptor.value === null || typeof descriptor.value !== 'object') && !Object.is(value, descriptor.value)) {
      throw new TypeError(`Inconsistent dimension frame field: ${key}`);
    }
    lowered[key] = LENGTH_FIELDS.has(key) && value !== null && typeof value === 'object' ? extent(value) : value;
  }
  return layout.frame(lowered);
}

/** Cold same-unit dimensional arithmetic. No geometry reads, expression interpreter,
 * per-frame layout calculation, implicit unit conversion or native ownership. */
export const dimension = Object.freeze({
  dp: value => quantity('dp', value),
  percent: value => quantity('percent', value),
  fr: value => quantity('fr', value),
  add: (a, b) => pair(a, b, (x, y) => x + y),
  subtract: (a, b) => pair(a, b, (x, y) => x - y),
  scale,
  min: (a, b) => pair(a, b, Math.min),
  max: (a, b) => pair(a, b, Math.max),
  clamp, lerp, extent, track, frame,
});
