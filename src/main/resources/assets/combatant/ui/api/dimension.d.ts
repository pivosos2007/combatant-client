/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiFrameConstraints } from './layout.js';
import type { UiModifier } from './ui.js';

export type UiDimensionUnit = 'dp' | 'percent' | 'fr';
declare const quantityIdentity: unique symbol;
/** Immutable, folded quantity from this module. Value is signed binary64 until
 * native lowering. Percent values are percentage points (50 means 50%). */
export type UiDimension<U extends UiDimensionUnit = UiDimensionUnit> = Readonly<{
  [quantityIdentity]: U;
  unit: U;
  value: number;
}>;
export type UiLength = UiDimension<'dp' | 'percent'>;
type LengthField = 'width' | 'height' | 'minWidth' | 'maxWidth' | 'maxHeight' | 'minHeight' | 'flexBasis';
/** Native scalar/policy fields remain valid; only the length fields admit quantities. */
export type UiDimensionFrame = Readonly<Omit<UiFrameConstraints, LengthField> & {
  [K in LengthField]?: UiFrameConstraints[K] | UiLength;
}>;
export declare const dimension: Readonly<{
  /** Logical UI units. Signed finite values are allowed during arithmetic. */
  dp(value: number): UiDimension<'dp'>;
  /** Relative percentage points; the native destination determines the axis and basis. */
  percent(value: number): UiDimension<'percent'>;
  /** Grid free-space weight; not a length or a frame extent. */
  fr(value: number): UiDimension<'fr'>;
  /** Same-unit constant folding; mixed units are rejected, including widened types at runtime. */
  add<U extends UiDimensionUnit>(a: UiDimension<U>, b: UiDimension<NoInfer<U>>): UiDimension<U>;
  subtract<U extends UiDimensionUnit>(a: UiDimension<U>, b: UiDimension<NoInfer<U>>): UiDimension<U>;
  scale<U extends UiDimensionUnit>(value: UiDimension<U>, factor: number): UiDimension<U>;
  min<U extends UiDimensionUnit>(a: UiDimension<U>, b: UiDimension<NoInfer<U>>): UiDimension<U>;
  max<U extends UiDimensionUnit>(a: UiDimension<U>, b: UiDimension<NoInfer<U>>): UiDimension<U>;
  clamp<U extends UiDimensionUnit>(value: UiDimension<U>, lower: UiDimension<NoInfer<U>>, upper: UiDimension<NoInfer<U>>): UiDimension<U>;
  /** Same-unit interpolation at an explicit fraction in [0,1]; no animation clock. */
  lerp<U extends UiDimensionUnit>(from: UiDimension<U>, to: UiDimension<NoInfer<U>>, progress: number): UiDimension<U>;
  /** Native nonnegative finite extent. Rejects overflow and nonzero binary32 underflow. */
  extent(value: UiDimension<'dp'>): number;
  extent(value: UiDimension<'percent'>): `${number}%`;
  extent(value: UiLength): number | `${number}%`;
  /** Fixed dp or strictly positive fr track, serialized by the existing Grid grammar. */
  track(value: UiDimension<'dp' | 'fr'>): string;
  /** Compile a frame using the existing native frame validation and modifier path.
   * Apply to the original node; no layout or geometry subscription is introduced. */
  frame(constraints: UiDimensionFrame): UiModifier;
}>;
