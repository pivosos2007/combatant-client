/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/** Internal shared size predicate contract. Logical extents compare as native binary32. */
export function nativeDimension(value, name) {
  // Reject negative values before rounding, including negative subnormals.
  const rounded = typeof value === 'number' && value >= 0 ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded)) {
    throw new TypeError(`${name} must be a nonnegative finite native float.`);
  }
  return rounded === 0 ? 0 : rounded;
}

/** Compile a nonempty half-open rectangle. Undefined bounds are unbounded;
 * supplied values must be finite. No geometry measurement is performed.
 * @throws {TypeError} For missing bounds or invalid dimensions.
 * @throws {RangeError} For an empty interval at native precision.
 */
export function compileSizeBounds(minWidth, maxWidth, minHeight, maxHeight, label) {
  if (minWidth === undefined && maxWidth === undefined && minHeight === undefined && maxHeight === undefined) {
    throw new TypeError(`${label} requires at least one size bound.`);
  }
  const left = minWidth === undefined ? 0 : nativeDimension(minWidth, `${label} minWidth`);
  const right = maxWidth === undefined ? Infinity : nativeDimension(maxWidth, `${label} maxWidth`);
  const top = minHeight === undefined ? 0 : nativeDimension(minHeight, `${label} minHeight`);
  const bottom = maxHeight === undefined ? Infinity : nativeDimension(maxHeight, `${label} maxHeight`);
  if (left >= right || top >= bottom) {
    throw new RangeError(`${label} size intervals must be nonempty at native float precision.`);
  }
  return new Float32Array([left, right, top, bottom]);
}

/** Check a validated logical size against four compiled bounds at the given offset. */
export function containsSize(bounds, offset, width, height) {
  return width >= bounds[offset] && width < bounds[offset + 1] &&
    height >= bounds[offset + 2] && height < bounds[offset + 3];
}
