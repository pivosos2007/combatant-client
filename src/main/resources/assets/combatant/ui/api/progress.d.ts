/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiChildInput, UiNode } from './ui.js';

export type UiProgressProjection = Readonly<
  | { mode: 'determinate'; value: number; fraction: number }
  | { mode: 'indeterminate'; value: null; fraction: null }
>;
export type UiProgressSurface = Readonly<{
  key: string; width: number; height: number;
  direction?: 'stack' | 'row' | 'column'; gap?: number;
  /** Passive normalized content only. */
  children?: UiChildInput;
}>;
export type UiProgressSegment = Readonly<{ start: number; end: number }>;
export type UiProgressArcSample = Readonly<{ startAngle: number; sweepAngle: number }>;
type UiProgressPaint = Readonly<{ key: string; track: string; fill: string }>;
export type UiLinearProgress = UiProgressPaint & Readonly<{ width: number; height: number }> & (
  | { fraction: number; segment?: never }
  | { fraction: null; segment?: UiProgressSegment }
);
export type UiRadialProgress = UiProgressPaint & Readonly<{ size: number; thickness: number }> & (
  | { fraction: number; sample?: never }
  | { fraction: null; sample?: UiProgressArcSample }
);

/** Independent owner-sampled progress; keys remain stable when segments reorder. */
export type UiSegmentedProgressItem = Readonly<{ key: string; fraction: number; fill?: string }>;
export type UiSegmentedProgress = Readonly<{
  key: string; width: number; height: number; gap?: number;
  track: string; fill: string; segments: readonly UiSegmentedProgressItem[];
}>;

export declare const progress: Readonly<{
  /** Clipped display projection; null denotes indeterminate. Equal bounds give zero. */
  project(value: number | null, min?: number, max?: number): UiProgressProjection;
  surface(options: UiProgressSurface): UiNode;
  /** Normalized interval supplied by the owner; default indeterminate interval is static. */
  linear(options: UiLinearProgress): UiNode;
  /** Native arc paint with stable keys. A sample is not a timeline, timer or playback handle. */
  radial(options: UiRadialProgress): UiNode;
  /** Equal logical slots; 1–1024 segments, normalized fractions and finite native extents.
   * No input ownership, time advancement or model edits. */
  segmented(options: UiSegmentedProgress): UiNode;
}>;
