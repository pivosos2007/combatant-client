/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/** Explicit clipping of finite numeric input. Does not coerce, snap or write host values. */
function clamp(value, min, max) {
  if (!Number.isFinite(value)) throw new TypeError('Value must be a finite number.');
  if (!Number.isFinite(min)) throw new TypeError('Minimum must be a finite number.');
  if (!Number.isFinite(max)) throw new TypeError('Maximum must be a finite number.');
  if (min > max) throw new RangeError('Minimum must not exceed maximum.');
  return Math.max(min, Math.min(max, value));
}

function fractionOfClamped(value, min, max) {
  if (value === min) return 0; // Includes a degenerate range.
  if (value === max) return 1;
  const span = max - min;
  if (Number.isFinite(span)) return (value - min) / span;
  // Opposite-sign finite endpoints can overflow a binary64 subtraction.
  // Scaling all operands equally preserves the ratio without an infinite span.
  return (value * 0.5 - min * 0.5) / (max * 0.5 - min * 0.5);
}

function fraction(value, min, max) {
  return fractionOfClamped(clamp(value, min, max), min, max);
}

function project(value, min, max) {
  const displayed = clamp(value, min, max);
  return { value: displayed, fraction: fractionOfClamped(displayed, min, max) };
}

/** Local native coordinates; captured drags may extend beyond the control bounds.
 * Invalid geometry is not a value proposal. Clip before division to avoid overflow. */
function pointerFraction(geometry, axis = 'x', reverse = false) {
  if (geometry == null || typeof geometry !== 'object' ||
      (axis !== 'x' && axis !== 'y') || typeof reverse !== 'boolean') return null;
  const offset = axis === 'x' ? geometry.localX : geometry.localY;
  const extent = axis === 'x' ? geometry.width : geometry.height;
  if (!Number.isFinite(offset) || !Number.isFinite(extent) || extent <= 0) return null;
  const fraction = Math.max(0, Math.min(extent, offset)) / extent;
  return reverse ? 1 - fraction : fraction;
}

function interpolate(fraction, min, max) {
  if (fraction === 0) return min;
  if (fraction === 1) return max;
  const span = max - min;
  // An overflowing span implies opposite-sign endpoints; the weighted sum is finite.
  const value = Number.isFinite(span) ? min + span * fraction :
    min * (1 - fraction) + max * fraction;
  return Math.max(min, Math.min(max, value));
}

/** Numeric wire proposal for a bounded slider. Only representational rounding is applied;
 * model-specific step, normalization, permission and commit policy remain native. */
function pointerValue(kind, geometry, min, max, axis = 'x', reverse = false) {
  if (!Number.isFinite(min) || !Number.isFinite(max) || min >= max) return null;
  switch (kind) {
    case 'i32':
      if (!Number.isInteger(min) || !Number.isInteger(max) || min < -2147483648 || max > 2147483647) return null;
      break;
    case 'f32':
      if (!Number.isFinite(Math.fround(min)) || !Number.isFinite(Math.fround(max))) return null;
      break;
    case 'f64': break;
    default: return null; // No approximate i64 conversion.
  }
  const fraction = pointerFraction(geometry, axis, reverse);
  if (fraction === null) return null;
  const value = interpolate(fraction, min, max);
  const proposal = kind === 'i32' ? Math.round(value) : kind === 'f32' ? Math.fround(value) : value;
  return proposal === 0 ? 0 : proposal;
}

// No coercion, implicit radix, locale parsing or partial-token acceptance.
const INTEGER_TEXT = /^[+-]?[0-9]+(?![\s\S])/u;
const DECIMAL_TEXT = /^[+-]?(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?(?![\s\S])/u;
const MAX_I64 = (1n << 63n) - 1n;

/** Complete decimal editor token to a wire value. Model range and step stay native.
 * Bound input before parsing; invalid/intermediate tokens are not value proposals. */
function parseValue(kind, text) {
  if (typeof text !== 'string' || text.length === 0 || text.length > 65536) return null;
  if (kind === 'i32' || kind === 'i64') {
    if (!INTEGER_TEXT.test(text)) return null;
    if (kind === 'i32') {
      const value = Number(text);
      return Number.isInteger(value) && value >= -2147483648 && value <= 2147483647 ? value || 0 : null;
    }
    // Leading zeroes do not enlarge the magnitude. Never construct an unbounded BigInt.
    let first = text[0] === '+' || text[0] === '-' ? 1 : 0;
    while (first < text.length && text.charCodeAt(first) === 48) first++;
    if (first === text.length) return 0;
    if (text.length - first > 19) return null;
    const digits = text.slice(first);
    const value = BigInt(digits) * (text[0] === '-' ? -1n : 1n);
    if (value < -MAX_I64 - 1n || value > MAX_I64) return null;
    const numeric = Number(value);
    return Number.isSafeInteger(numeric) ? numeric : value;
  }
  if ((kind !== 'f32' && kind !== 'f64') || !DECIMAL_TEXT.test(text)) return null;
  const value = kind === 'f32' ? Math.fround(Number(text)) : Number(text);
  return Number.isFinite(value) ? value || 0 : null;
}

/** Stateless presentation and proposals; native bindings own model normalization and edits. */
export const range = Object.freeze({ clamp, fraction, project, pointerFraction, pointerValue, parseValue });
