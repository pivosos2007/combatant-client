/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiMotionEasing } from './interaction.js';
import type { UiInlineStyle, UiNode } from './ui.js';

/** Ordered depth item: a normalized node, or a node with retained enter/exit progress. */
export type UiDepthStackItem =
  | UiNode
  | Readonly<{ node: UiNode; progress?: number }>;
export type UiDepthStackProps = Readonly<{
  /** Stable container key used for reconciliation and item wrapper keys. */
  key: string;
  /** Children ordered back-to-front; the last child is the front card. */
  children?: readonly UiDepthStackItem[];
  style?: UiInlineStyle;
  class?: string;
  className?: string;
  /** Spacing between fully expanded cards in logical UI units. Defaults to 12. */
  gap?: number;
  /** Visible top overlap of each collapsed deeper card in logical UI units. Defaults to 12. */
  peek?: number;
  /** Front surface corner radius guarded by collapsed layers in logical units. Defaults to 0. */
  cornerRadius?: number;
  /** Target expansion: false/0 collapsed, true/1 expanded, or a fraction in [0, 1]. */
  expanded?: boolean | number;
  /** Retained expansion/enter/exit transition duration in integral milliseconds. Defaults to 400. */
  durationMs?: number;
  /** Retained transition easing name. Defaults to ease-in-out-cubic. */
  easing?: UiMotionEasing;
  /** Container hit-test eligibility; child nodes keep their own input ownership. Defaults to false. */
  interactive?: boolean;
  /** Container pointer-events policy. Defaults to none. */
  pointerEvents?: 'auto' | 'none';
}>;
export declare const depthStack: Readonly<{
  /**
   * Creates a normalized native STACK with retained layered layout. Each item is wrapped
   * in a `layer: true` shell keyed by itemKey with ascending z-order, full natural height
   * and no clip. Native layout overlaps deeper layers behind the next card by `peek`
   * (guarded by `cornerRadius` for rounded bottom corners), animates positions into a
   * `gap` fan using retained layout motion, scales deeper layers for depth while collapsed,
   * and applies whole-card enter/exit opacity without script timers.
   */
  create(props: UiDepthStackProps): UiNode;
  /** Exact wrapper key for a child key inside a stack key. */
  itemKey(stackKey: string, childKey: string): string;
}>;
