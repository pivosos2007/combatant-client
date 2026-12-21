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

export type UiChartPoint = Readonly<{ x: number; y: number }>;
type UiChartSeriesBase = Readonly<{
  /** Stable series identity; unique within one chart. */
  key: string;
  /** Nonblank series name recorded in chart accessibility metadata; visible legend remains caller-owned. */
  label: string;
  curve?: 'linear' | 'spline' | 'smooth';
  stroke: UiPathFillPaint;
  strokeWidth?: number;
  fill?: UiPathFillPaint;
  baselineValue?: number;
  lineCap?: 'butt' | 'round' | 'square';
  lineJoin?: 'miter' | 'round' | 'bevel';
}>;
export type UiChartSlotSeries = UiChartSeriesBase & Readonly<{
  /** Dense finite data slots, 0..historySlots entries (maximum 2048). */
  values: readonly number[];
}>;
export type UiChartPointSeries = UiChartSeriesBase & Readonly<{
  /** Dense explicit data-space points mapped by the native viewBox; 0..2048 entries. */
  values: readonly UiChartPoint[];
}>;
export type UiChartSeries = UiChartSlotSeries | UiChartPointSeries;
/** Caller-supplied data-space tick. Charts do not generate scales or tick positions. */
export type UiChartTick = Readonly<{
  value: number;
  label?: string;
  color?: UiResolvedColor;
}>;
export type UiChartAccessibility = Readonly<{
  role: 'img';
  label: string;
  description?: string;
  series: readonly Readonly<{ key: string; label: string }>[];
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

type UiChartOptionsBase = Readonly<{
  key: string;
  label: string;
  description?: string;
  width: number;
  height: number;
  yDomain: readonly [number, number];
  /** Optional explicit y data-space ticks; values must lie within yDomain and be unique. */
  yTicks?: readonly UiChartTick[];
  gridColor?: UiResolvedColor;
  labelColor?: UiResolvedColor;
  tickLabelSize?: number;
}>;
export type UiChartOptions = UiChartOptionsBase & (
  | Readonly<{
    /** Fixed native history slots; series use numeric slot arrays and xTicks use slot coordinates. */
    historySlots: number;
    xDomain?: never;
    /** 1..8 uniquely keyed single-series definitions sharing historySlots and yDomain. */
    series: readonly UiChartSlotSeries[];
    /** Optional explicit slot-coordinate x ticks in [0, max(1, historySlots - 1)]. */
    xTicks?: readonly UiChartTick[];
  }>
  | Readonly<{
    /** Explicit ascending x domain; series use {x,y} points mapped by the native viewBox. */
    xDomain: readonly [number, number];
    historySlots?: never;
    /** 1..8 uniquely keyed point series sharing xDomain and yDomain. */
    series: readonly UiChartPointSeries[];
    /** Optional explicit x data-space ticks; values must lie within xDomain and be unique. */
    xTicks?: readonly UiChartTick[];
  }>
);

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
  /** One passive native plot with 1..8 native path series and optional caller-supplied data-space ticks.
   * Tick gridlines and labels use native vector coordinates; no scales, tick math or measured margins are computed. */
  chart(options: UiChartOptions): UiVectorNode;
  /** One passive determinate radial meter over progress.radial with clipped accessibility metadata. */
  gauge(options: UiGaugeOptions): UiNode;
}>;
