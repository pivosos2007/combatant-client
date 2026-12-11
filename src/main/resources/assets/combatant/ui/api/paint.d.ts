/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/** Runtime validation accepts #RRGGBB or #AARRGGBB, eight digits are always alpha-first. */
export type UiResolvedColor = `#${string}`;
export type UiSolidFill = Readonly<{ fill: UiResolvedColor }>;
export type UiLinearFill = Readonly<{
  startColor: UiResolvedColor;
  endColor: UiResolvedColor;
  angle: number;
  offset: number;
}>;
export type UiCornerFill = Readonly<{
  topLeftColor: UiResolvedColor;
  topRightColor: UiResolvedColor;
  bottomRightColor: UiResolvedColor;
  bottomLeftColor: UiResolvedColor;
}>;
export type UiFillPaint = UiSolidFill | UiLinearFill | UiCornerFill;

export declare const color: Readonly<{
  /** Returns canonical uppercase #AARRGGBB. Six-digit input has alpha FF. */
  normalize(value: UiResolvedColor, label?: string): UiResolvedColor;
  /** Accepts a signed Java int or unsigned 32-bit representation of the same bits. */
  fromArgb(value: number): UiResolvedColor;
  /** Returns the signed Java int representation. */
  toArgbInt(value: UiResolvedColor): number;
  alphaByte(value: UiResolvedColor): number;
  /** Replaces, rather than multiplies, the alpha byte. RGB bits are preserved. */
  withAlphaByte(value: UiResolvedColor, alpha: number): UiResolvedColor;
}>;

/** Spread exactly one complete fill fragment into a fresh native ui.box init. */
export declare const paint: Readonly<{
  solid(value: UiResolvedColor): UiSolidFill;
  /** Angle uses native degrees (0 = right, 90 = down); offset uses logical UI units. */
  linear(start: UiResolvedColor, end: UiResolvedColor, angle?: number, offset?: number): UiLinearFill;
  /** Corner order is clockwise from top-left. */
  corners(topLeft: UiResolvedColor, topRight: UiResolvedColor, bottomRight: UiResolvedColor, bottomLeft: UiResolvedColor): UiCornerFill;
}>;
