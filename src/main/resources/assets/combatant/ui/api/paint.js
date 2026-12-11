/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const HEX = /^#[\da-f]{6}(?:[\da-f]{2})?$/i;

function normalize(value, label = 'Color') {
  if (typeof value !== 'string' || (value.length !== 7 && value.length !== 9) || !HEX.test(value)) {
    throw new TypeError(`${label} must be #RRGGBB or #AARRGGBB.`);
  }
  return (value.length === 7 ? '#FF' + value.slice(1) : value).toUpperCase();
}

function fromArgb(value) {
  if (!Number.isInteger(value) || value < -0x80000000 || value > 0xffffffff) {
    throw new TypeError('Packed ARGB must be a signed or unsigned 32-bit integer.');
  }
  return '#' + (value >>> 0).toString(16).padStart(8, '0').toUpperCase();
}

function toArgbInt(value) {
  return Number.parseInt(normalize(value).slice(1), 16) | 0;
}

function alphaByte(value) {
  return Number.parseInt(normalize(value).slice(1, 3), 16);
}

function withAlphaByte(value, alpha) {
  const resolved = normalize(value);
  if (!Number.isInteger(alpha) || alpha < 0 || alpha > 255) {
    throw new TypeError('Alpha must be an integer in [0, 255].');
  }
  return '#' + alpha.toString(16).padStart(2, '0').toUpperCase() + resolved.slice(3);
}

/** Resolved alpha-first color values; no theme lookup or implicit channel coercion. */
export const color = Object.freeze({ normalize, fromArgb, toArgbInt, alphaByte, withAlphaByte });

function nativeFloat(value, label) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded)) throw new TypeError(`${label} must be a finite native float.`);
  return rounded || 0;
}

/** Complete fill fragments for the existing native box/compound paint path. */
export const paint = Object.freeze({
  solid(value) {
    return Object.freeze({ fill: normalize(value) });
  },
  linear(start, end, angle = 90, offset = 0) {
    return Object.freeze({
      startColor: normalize(start, 'Start color'), endColor: normalize(end, 'End color'),
      angle: nativeFloat(angle, 'Gradient angle'), offset: nativeFloat(offset, 'Gradient offset'),
    });
  },
  corners(topLeft, topRight, bottomRight, bottomLeft) {
    return Object.freeze({
      topLeftColor: normalize(topLeft, 'Top-left color'),
      topRightColor: normalize(topRight, 'Top-right color'),
      bottomRightColor: normalize(bottomRight, 'Bottom-right color'),
      bottomLeftColor: normalize(bottomLeft, 'Bottom-left color'),
    });
  },
});
