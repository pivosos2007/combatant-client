/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiFlowProfile } from './layout.js';
import type { UiGridAreaProfile } from './grid-areas.js';
import type { UiInlineStyle, UiNode, UiSemanticComponent } from './ui.js';

/** One native strategy. Grid must contain exactly the same named areas as the component. */
export type UiAdaptiveStrategy<Name extends string> = Readonly<
  | { flow: UiFlowProfile; grid?: never }
  | { flow?: never; grid: Readonly<{ matrix: readonly (readonly (Name | '.')[])[]; profile?: UiGridAreaProfile }> }
>;
/** First-match size predicate: inclusive minimum, exclusive maximum, native binary32. */
export type UiAdaptiveStrategyRule<Name extends string> = Readonly<{
  layout: UiAdaptiveStrategy<Name>;
  minWidth?: number; maxWidth?: number; minHeight?: number; maxHeight?: number;
} & ({ minWidth: number } | { maxWidth: number } | { minHeight: number } | { maxHeight: number })>;
export type UiAdaptiveLayoutProps<Name extends string> = Readonly<{
  key: string;
  /** Explicit available logical dimensions, not measured by this component. */
  availableWidth: number;
  availableHeight: number;
  /** Exactly one normalized root per name; retain compatible keys/types across renders. */
  items: Readonly<Record<Name, UiNode>>;
  style?: UiInlineStyle;
  class?: string;
  children?: never;
  slots?: never;
}>;
export declare const adaptiveLayout: Readonly<{
  /**
   * Compile 1..256 distinct names and at most 256 alternatives once. The native panel
   * retains a fixed child order, regardless of record or grid matrix order. Each strategy
   * owns direct-child flow participation and grid placement, and panel display/direction/tracks.
   * Call with original child roots on each render. No extra per-child wrappers or reparenting.
   * Stable keys/types enable compatible native reconciliation; actual state/focus retention
   * requires native acceptance. No intrinsic fit, custom measure/arrange or geometry subscription.
   * @throws TypeError or RangeError for invalid declarations, snapshots or conflicting modifiers.
   */
  define<const Names extends readonly [string, ...string[]]>(id: string, names: Names,
    base: UiAdaptiveStrategy<NoInfer<Names[number]>>, rules?: readonly UiAdaptiveStrategyRule<NoInfer<Names[number]>>[]):
    UiSemanticComponent<UiAdaptiveLayoutProps<Names[number]>, never>;
}>;
