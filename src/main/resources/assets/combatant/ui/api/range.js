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

/** Read-side numeric presentation only; native bindings own quantization, editing and commits. */
export const range = Object.freeze({ clamp, fraction, project });
