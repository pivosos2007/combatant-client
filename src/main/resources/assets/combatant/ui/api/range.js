/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/**
 * Clips a finite number to an inclusive interval without model-specific step rounding.
 * @param {number} value - Candidate in the same units as both bounds.
 * @param {number} min - Finite lower bound, including an equal upper bound.
 * @param {number} max - Finite upper bound.
 * @returns {number} The clipped value in the input units.
 * @throws {TypeError} If an argument is not a finite number.
 * @throws {RangeError} If the lower bound exceeds the upper bound.
 */
function clamp(value, min, max) {
  if (!Number.isFinite(value)) throw new TypeError('Value must be a finite number.');
  if (!Number.isFinite(min)) throw new TypeError('Minimum must be a finite number.');
  if (!Number.isFinite(max)) throw new TypeError('Maximum must be a finite number.');
  if (min > max) throw new RangeError('Minimum must not exceed maximum.');
  return Math.max(min, Math.min(max, value));
}

/** Normalizes an already clipped finite value in ordered finite bounds. Equal bounds
 * yield zero; interior values use binary64 arithmetic and may round to an endpoint. */
function fractionOfClamped(value, min, max) {
  if (value === min) return 0; // Includes a degenerate range.
  if (value === max) return 1;
  const span = max - min;
  if (Number.isFinite(span)) return (value - min) / span;
  // Opposite-sign finite endpoints can overflow a binary64 subtraction.
  // Scaling all operands equally preserves the ratio without an infinite span.
  return (value * 0.5 - min * 0.5) / (max * 0.5 - min * 0.5);
}

/**
 * Clips and normalizes a value without modifying the model.
 * @param {number} value - Finite candidate.
 * @param {number} min - Finite lower bound.
 * @param {number} max - Finite upper bound, not less than min.
 * @returns {number} Fraction in [0, 1]; zero when the bounds are equal.
 * @throws {TypeError} If an argument is not a finite number.
 * @throws {RangeError} If min exceeds max.
 */
function fraction(value, min, max) {
  return fractionOfClamped(clamp(value, min, max), min, max);
}

/**
 * Computes the clipped display value and normalized fraction from one candidate.
 * @param {number} value - Finite candidate in the model's units.
 * @param {number} min - Finite lower bound.
 * @param {number} max - Finite upper bound, not less than min.
 * @returns {{value: number, fraction: number}} Fresh mutable record; fraction is zero for equal bounds.
 * @throws {TypeError} If an argument is not a finite number.
 * @throws {RangeError} If min exceeds max.
 */
function project(value, min, max) {
  const displayed = clamp(value, min, max);
  return { value: displayed, fraction: fractionOfClamped(displayed, min, max) };
}

/**
 * Normalizes a local pointer coordinate along one control axis.
 * Captured drags outside the bounds are clipped before division; the other axis is unused.
 * @param {object} geometry - Native event geometry with local offset and extent in the same logical units.
 * @param {'x'|'y'} [axis='x'] - Selects localX/width or localY/height.
 * @param {boolean} [reverse=false] - Exchanges the zero and one endpoints.
 * @returns {?number} Fraction in [0, 1], or null for unsupported axis, invalid reverse flag,
 * missing/nonfinite selected geometry, or nonpositive extent. Does not validate capture authority.
 */
function pointerFraction(geometry, axis = 'x', reverse = false) {
  if (geometry == null || typeof geometry !== 'object' ||
      (axis !== 'x' && axis !== 'y') || typeof reverse !== 'boolean') return null;
  const offset = axis === 'x' ? geometry.localX : geometry.localY;
  const extent = axis === 'x' ? geometry.width : geometry.height;
  if (!Number.isFinite(offset) || !Number.isFinite(extent) || extent <= 0) return null;
  const fraction = Math.max(0, Math.min(extent, offset)) / extent;
  return reverse ? 1 - fraction : fraction;
}

/** Maps a fraction in [0, 1] to ordered finite endpoints, preserving the exact
 * endpoints and clipping binary64 rounding error before wire conversion. */
function interpolate(fraction, min, max) {
  if (fraction === 0) return min;
  if (fraction === 1) return max;
  const span = max - min;
  // An overflowing span implies opposite-sign endpoints; the weighted sum is finite.
  const value = Number.isFinite(span) ? min + span * fraction :
    min * (1 - fraction) + max * fraction;
  return Math.max(min, Math.min(max, value));
}

/**
 * Forms a numeric wire proposal from local drag geometry and nondegenerate finite bounds.
 * @param {'i32'|'f32'|'f64'} kind - Wire representation. Exact i64 is not interpolated.
 * @param {object} geometry - Local offset and extent; see pointerFraction.
 * @param {number} min - Lower endpoint; i32 requires a signed 32-bit integer.
 * @param {number} max - Upper endpoint, strictly greater than min.
 * @param {'x'|'y'} [axis='x'] - Selected local axis.
 * @param {boolean} [reverse=false] - Reverses the interval direction.
 * @returns {?number} Clipped interpolation rounded with Math.round (ties toward positive infinity)
 * for i32, Math.fround for f32, or unchanged binary64 for f64; null for invalid geometry,
 * representation or bounds. f32 endpoints need only round to finite floats, so rounding can
 * move a proposal beyond a nonrepresentable authored endpoint. Zero is normalized to +0.
 * The result is a proposal, not an admitted edit or a model-specific step-normalized value.
 */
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

/**
 * Parses a complete ASCII decimal editor token into a wire value without applying model bounds.
 * @param {'i32'|'i64'|'f32'|'f64'} kind - Target numeric representation.
 * @param {string} text - 1–65536 UTF-16 code units; optional sign, no whitespace or radix prefix.
 * Integer kinds require digits only after the sign; floating kinds also accept decimal points
 * and exponents. Incomplete editor tokens are rejected.
 * @returns {number|bigint|null} Exact signed integer (i64 uses bigint outside the safe Number range),
 * finite rounded float/double, or null for unsupported kind, malformed text, overflow or invalid length.
 * Floating underflow may round to zero; all zero results are +0. No permission check or host write occurs.
 */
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

/** Stateless numeric presentation and proposal helpers. Native setting bindings own
 * edit admission, model normalization, preview, commit and cancellation. */
export const range = Object.freeze({ clamp, fraction, project, pointerFraction, pointerValue, parseValue });
