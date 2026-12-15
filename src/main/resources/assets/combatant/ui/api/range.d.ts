/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/** Fresh display projection; readonly at the type level, not frozen at runtime. */
export type UiRangeProjection = Readonly<{
  /** Clipped display value, not a new authoritative model value. */
  value: number;
  /** Position within the ordered bounds, in [0, 1]; zero for a degenerate range. */
  fraction: number;
}>;

/** Geometry from a local pointer/drag event, in logical UI units relative to the
 * control origin. Coordinates may extend beyond its extent during capture.
 * This detached geometry is not evidence that a capture is still admitted. */
export type UiPointerGeometry = Readonly<{ localX: number; localY: number; width: number; height: number }>;
/** Selects the local coordinate and its matching width or height. */
export type UiPointerAxis = 'x' | 'y';
/** Numeric wire kinds that support bounded interpolation; exact i64 is parse-only. */
export type UiPointerNumericKind = 'i32' | 'f32' | 'f64';

/** Stateless projection and proposals; no model-specific step rounding or host writes. */
export declare const range: Readonly<{
  /**
   * Clips a finite candidate to inclusive bounds in the same units.
   * @returns The clipped value; equal bounds are permitted.
   * @throws TypeError for nonfinite or nonnumeric arguments.
   * @throws RangeError for reversed bounds.
   */
  clamp(value: number, min: number, max: number): number;
  /**
   * Clips then normalizes in binary64 precision.
   * @returns Fraction in [0, 1]; zero for equal bounds.
   * @throws TypeError for nonfinite or nonnumeric arguments.
   * @throws RangeError for reversed bounds.
   */
  fraction(value: number, min: number, max: number): number;
  /**
   * Computes both fields from the same clipped candidate without changing the model.
   * @returns Fresh projection, typed readonly but not frozen.
   * @throws TypeError for nonfinite or nonnumeric arguments.
   * @throws RangeError for reversed bounds.
   */
  project(value: number, min: number, max: number): UiRangeProjection;
  /**
   * Clips the selected local coordinate before dividing by its positive extent.
   * @param axis Defaults to x; the unselected axis is not inspected.
   * @param reverse Defaults to false; true swaps the endpoints.
   * @returns Fraction in [0, 1], or null for invalid selected geometry, axis or reverse flag.
   */
  pointerFraction(geometry: UiPointerGeometry, axis?: UiPointerAxis, reverse?: boolean): number | null;
  /**
   * Parses a complete signed ASCII decimal integer token of at most 65536 UTF-16 code units.
   * @returns Exact signed I64, using bigint outside the safe Number range, or null for
   * malformed, empty, oversized or overflowing tokens. No whitespace, fraction or exponent.
   * Zero is normalized to +0; model constraints are not applied.
   */
  parseValue(kind: 'i64', text: string): number | bigint | null;
  /**
   * Parses a complete ASCII decimal token of 1–65536 UTF-16 code units.
   * I32 requires a signed integer; floats also admit decimal points and exponents.
   * @returns Finite wire value or null on invalid input/overflow. Floating underflow may
   * produce +0; float conversion uses binary32 rounding for f32.
   */
  parseValue(kind: UiPointerNumericKind, text: string): number | null;
  /** Numeric-kind union overload; uses the corresponding parsing contract above. */
  parseValue(kind: UiPointerNumericKind | 'i64', text: string): number | bigint | null;
  /**
   * Maps local geometry to finite bounds with min strictly less than max.
   * I32 endpoints must be signed 32-bit integers; f32 endpoints must round to finite floats.
   * @returns Wire proposal, or null for invalid input. I32 rounds ties toward positive infinity;
   * f32 rounding can move beyond an authored endpoint that is not exactly representable.
   * Native admission and model-specific step/preview/commit policy remain separate.
   */
  pointerValue(kind: UiPointerNumericKind, geometry: UiPointerGeometry, min: number, max: number,
    axis?: UiPointerAxis, reverse?: boolean): number | null;
}>;
