/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

export type UiRangeProjection = Readonly<{
  /** Clipped display value, not a new authoritative model value. */
  value: number;
  /** Position within the ordered bounds, in [0, 1]; zero for a degenerate range. */
  fraction: number;
}>;

/** Stateless projection of finite binary64 values; no step rounding or host writes. */
export declare const range: Readonly<{
  /** Clips to ordered bounds. Rejects nonfinite/non-number inputs and reversed bounds. */
  clamp(value: number, min: number, max: number): number;
  /** Clips then normalizes. Equal bounds return zero, including for values above the bound. */
  fraction(value: number, min: number, max: number): number;
  /** Computes both fields from the same clipped value in one pass. */
  project(value: number, min: number, max: number): UiRangeProjection;
}>;
