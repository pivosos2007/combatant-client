/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiNode, UiVectorNode } from './ui.js';
import type { UiLinearFill, UiResolvedColor, UiSolidFill } from './paint.js';

/** Native path paint accepts solid or two-color path-progress paint, never corner fills. */
export type UiPathFillPaint = UiSolidFill | UiLinearFill;
export type UiSparklineAccessibility = Readonly<{
  role: 'img';
  label: string;
  description?: string;
}>;
export type UiGaugeAccessibility = Readonly<{
  role: 'meter';
  label: string;
  description?: string;
  /** Display value clipped to [min, max] by progress.project. */
  value: number;
  min: number;
  max: number;
}>;

export type UiSparklineOptions = Readonly<{
  key: string;
  /** Nonblank short text alternative; stored in meta.accessibility for future native exposure. */
  label: string;
  description?: string;
  width: number;
  height: number;
  /** Dense finite data slots, 0..2048 entries. Empty and single-value series produce empty native paths. */
  values: readonly number[];
  /** Fixed slot count; at least values.length, 1..2048. Smaller histories are right-aligned by native code. */
  historySlots: number;
  /** Explicit finite ascending data range. No automatic domain calculation occurs in JavaScript. */
  yDomain: readonly [number, number];
  curve?: 'linear' | 'spline' | 'smooth';
  /** paint.solid or paint.linear with default angle 90 and offset 0; path gradients follow path progress. */
  stroke: UiPathFillPaint;
  strokeWidth?: number;
  /** Enables the native area fill; baselineValue defaults to 0 and must stay within yDomain. */
  fill?: UiPathFillPaint;
  baselineValue?: number;
  lineCap?: 'butt' | 'round' | 'square';
  lineJoin?: 'miter' | 'round' | 'bevel';
}>;

export type UiGaugeOptions = Readonly<{
  key: string;
  /** Nonblank short text alternative; stored in meta.accessibility for future native exposure. */
  label: string;
  description?: string;
  /** Determinate scalar measurement; use progress.radial for indeterminate progress. */
  value: number;
  min?: number;
  max?: number;
  size: number;
  thickness: number;
  track: UiResolvedColor;
  fill: UiResolvedColor;
}>;

/** Passive visualization authoring over existing native plot, path, progress and paint records. */
export declare const visualization: Readonly<{
  /** One passive native plot with a single native path series. No JS geometry, axes or data engine is added. */
  sparkline(options: UiSparklineOptions): UiVectorNode;
  /** One passive determinate radial meter over progress.radial with clipped accessibility metadata. */
  gauge(options: UiGaugeOptions): UiNode;
}>;
