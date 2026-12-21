/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/** @internal Logical extent conversion to a nonnegative finite native binary32 value.
 * Rejects negative values before rounding, including negative subnormals. */
export declare function nativeDimension(value: number, name: string): number;
/** @internal Compile nonempty half-open size bounds [minWidth, maxWidth, minHeight, maxHeight].
 * Undefined bounds remain unbounded; supplied values must be finite native extents. */
export declare function compileSizeBounds(
  minWidth: number | undefined, maxWidth: number | undefined,
  minHeight: number | undefined, maxHeight: number | undefined, label: string
): Float32Array;
/** @internal Test a validated logical size against four compiled bounds at the given offset. */
export declare function containsSize(bounds: Float32Array, offset: number, width: number, height: number): boolean;
