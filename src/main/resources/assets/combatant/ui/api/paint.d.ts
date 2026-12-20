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
/** The stroke field carries the maximum-alpha endpoint for native submission admission. */
export type UiLinearStroke = Readonly<{
  stroke: UiResolvedColor;
  strokeStartColor: UiResolvedColor;
  strokeEndColor: UiResolvedColor;
  strokeAngle: number;
  strokeOffset: number;
}>;
export type UiCornerStroke = Readonly<{
  stroke: UiResolvedColor;
  strokeTopLeftColor: UiResolvedColor;
  strokeTopRightColor: UiResolvedColor;
  strokeBottomRightColor: UiResolvedColor;
  strokeBottomLeftColor: UiResolvedColor;
}>;
export type UiStrokePaint = UiLinearStroke | UiCornerStroke;
/** Explicitly selects solid text even when old gradient properties are present. */
export type UiSolidTextPaint = Readonly<{ color: UiResolvedColor; textGradient: false }>;
/** Native line-local gradient; color is the solid start-color fallback. */
export type UiLinearTextPaint = Readonly<{
  color: UiResolvedColor;
  textGradient: true;
  gradientStartColor: UiResolvedColor;
  gradientEndColor: UiResolvedColor;
  gradientAngle: number;
}>;
export type UiTextPaint = UiSolidTextPaint | UiLinearTextPaint;
export type UiPathPaintFill = UiSolidFill | UiLinearFill;
export type UiPathPaintOptions = Readonly<{
  /** Nonnegative native float stroke width; omit to keep the native default. */
  strokeWidth?: number;
}> & (
  | Readonly<{ stroke: UiPathPaintFill; fill?: never; baselineValue?: never }>
  | Readonly<{ stroke?: UiPathPaintFill; fill: UiPathPaintFill; baselineValue?: number }>
);
/** Native ui.path paint fragment; path gradients follow path progress, not box angle/offset. */
export type UiPathPaint = Readonly<{
  stroke?: UiResolvedColor;
  strokeStartColor?: UiResolvedColor;
  strokeEndColor?: UiResolvedColor;
  strokeWidth?: number;
  area?: true;
  fill?: UiResolvedColor;
  fillStartColor?: UiResolvedColor;
  fillEndColor?: UiResolvedColor;
  baselineValue?: number;
}>;
/** Straight RGB bytes (not premultiplied), in red/green/blue order. */
export type UiRgb = [red: number, green: number, blue: number];
/** Straight RGBA bytes, with alpha last in this tuple only. */
export type UiRgba = [red: number, green: number, blue: number, alpha: number];
/** HSV coordinates in degrees and percentages, including straight alpha. */
export type UiHsva = { hue: number; saturation: number; brightness: number; alpha: number };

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
  /** Explicitly clip finite input to finite ordered bounds. Nonfinite values are rejected. */
  clamp(value: number, min: number, max: number): number;
  /** Wrap finite degrees to [0, 360). */
  wrapHue(value: number): number;
  /** Finite channels in [0, 255], rounded to nearest byte; alpha defaults to 255. */
  fromRgb(red: number, green: number, blue: number, alpha?: number): UiResolvedColor;
  /** Decode straight, unpremultiplied RGBA bytes; six-digit input has alpha 255. */
  toRgba(value: UiResolvedColor): UiRgba;
  /** Hue in degrees; saturation and brightness in [0, 100]. Returns RGB bytes. */
  hsvToRgb(hue: number, saturation: number, brightness: number): UiRgb;
  /** HSV as above, alpha percent in [0, 100] (default 100); output is alpha-first. */
  fromHsv(hue: number, saturation: number, brightness: number, alpha?: number): UiResolvedColor;
  /** Decode HSV/alpha. Achromatic input uses the caller's hue hint (default 0); no state is retained. */
  toHsv(value: UiResolvedColor, achromaticHue?: number): UiHsva;
}>;

/** Complete paint fragments for native boxes, strokes and text. */
export declare const paint: Readonly<{
  /** Lower one complete fill fragment to independent stroke properties for native flexible boxes,
   * primitives and compounds. Supply strokeWidth separately. Do not mix with other stroke
   * color fragments or strokeReactive. Solid strokes use four identical explicit corners.
   * This is not a variable-gradient, named-shape, text or connector paint contract. */
  stroke(fill: UiLinearFill): UiLinearStroke;
  stroke(fill: UiSolidFill | UiCornerFill): UiCornerStroke;
  stroke(fill: UiFillPaint): UiStrokePaint;
  /** Lower one fill to native ui.text props. Spread into the props bag of a fresh text node.
   * Linear gradients are evaluated separately for each line; nonzero offsets and corner
   * fills are unsupported. Single-line fade, marquee and horizontal offset can select the
   * native solid-color path instead of gradient rendering; color then uses the start color.
   * Do not mix with other text color/gradient declarations or colorReactive. */
  text(fill: UiSolidFill): UiSolidTextPaint;
  text(fill: UiLinearFill): UiLinearTextPaint;
  text(fill: UiSolidFill | UiLinearFill): UiTextPaint;
  /** Lower path stroke and area fill fragments for ui.path. Uses solid or two-color linear
   * paint only; linear angle must remain 90 and offset 0 because native path gradients follow
   * path progress. Corner fills and baselineValue without fill are rejected. */
  path(options: UiPathPaintOptions): UiPathPaint;
  solid(value: UiResolvedColor): UiSolidFill;
  /** Angle uses native degrees (0 = right, 90 = down); offset uses logical UI units. */
  linear(start: UiResolvedColor, end: UiResolvedColor, angle?: number, offset?: number): UiLinearFill;
  /** Corner order is clockwise from top-left. */
  corners(topLeft: UiResolvedColor, topRight: UiResolvedColor, bottomRight: UiResolvedColor, bottomLeft: UiResolvedColor): UiCornerFill;
}>;
