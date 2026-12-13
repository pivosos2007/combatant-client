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

/** Geometry from a native local pointer/drag event, independent of input admission. */
export type UiPointerGeometry = Readonly<{ localX: number; localY: number; width: number; height: number }>;
export type UiPointerAxis = 'x' | 'y';
/** The shared range presentation does not approximate exact i64 values. */
export type UiPointerNumericKind = 'i32' | 'f32' | 'f64';

/** Stateless projection and proposals; no model-specific step rounding or host writes. */
export declare const range: Readonly<{
  /** Clips to ordered bounds. Rejects nonfinite/non-number inputs and reversed bounds. */
  clamp(value: number, min: number, max: number): number;
  /** Clips then normalizes. Equal bounds return zero, including for values above the bound. */
  fraction(value: number, min: number, max: number): number;
  /** Computes both fields from the same clipped value in one pass. */
  project(value: number, min: number, max: number): UiRangeProjection;
  /** Clips to [0,1] along the selected axis, optionally reversing it. Invalid geometry returns null. */
  pointerFraction(geometry: UiPointerGeometry, axis?: UiPointerAxis, reverse?: boolean): number | null;
  /** Parses one complete ASCII decimal token (no whitespace or locale separators). Integer kinds
   * reject fractions/exponents; floating kinds admit decimal exponents. Invalid or overflowing
   * tokens return null. i64 is exact and uses bigint outside the safe Number range. */
  parseValue(kind: 'i64', text: string): number | bigint | null;
  parseValue(kind: UiPointerNumericKind, text: string): number | null;
  parseValue(kind: UiPointerNumericKind | 'i64', text: string): number | bigint | null;
  /** Maps to ordered finite, nondegenerate bounds. Rounds only to the selected wire representation. */
  pointerValue(kind: UiPointerNumericKind, geometry: UiPointerGeometry, min: number, max: number,
    axis?: UiPointerAxis, reverse?: boolean): number | null;
}>;
