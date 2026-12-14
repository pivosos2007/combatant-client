/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier } from './ui.js';

/** All specified classes/states and the optional scope must match one context. */
export type UiCascadeSimpleSelector = Readonly<{
  classes?: readonly string[];
  /** Missing observations match neither true nor false. */
  states?: Readonly<Record<string, boolean>>;
  scope?: string;
}>;
export type UiCascadeSelector = UiCascadeSimpleSelector & Readonly<{
  /** Matches any single supplied ancestor, never a combination of different ancestors. */
  ancestor?: UiCascadeSimpleSelector;
}>;
export type UiCascadeContextEntry = Readonly<{
  classes?: readonly string[];
  states?: Readonly<Record<string, boolean>>;
  /** Effective scope names supplied by the caller, including inherited scopes if desired. */
  scopes?: readonly string[];
}>;
export type UiCascadeContext = UiCascadeContextEntry & Readonly<{
  /** At most 64 explicit ancestor snapshots; the current node is not an ancestor. */
  ancestors?: readonly UiCascadeContextEntry[];
}>;
export type UiCascadeRule = Readonly<{ when: UiCascadeSelector; style: UiInlineStyle }>;
/** Fixed class/scope and ancestor snapshot. Current-node states are passed separately. */
export type UiPreparedCascadeContext = Readonly<Omit<UiCascadeContext, 'states'> & { states?: never }>;
export type UiPreparedCascade = (states?: Readonly<Record<string, boolean>>) => UiModifier;
export type UiCascade = {
  (context?: UiCascadeContext): UiModifier;
  /** Captures classes, scopes and complete ancestor observations once. Reprepare when
   * any of those change. Each call supplies the complete current-node state observation;
   * omitted states are unknown. Reuses the last modifier when matching rules are unchanged.
   * Previously returned modifiers remain valid and independent of later selections. */
  prepare(context?: UiPreparedCascadeContext): UiPreparedCascade;
};

export declare const styleCascade: Readonly<{
  /**
   * Compiles up to 256 rules. Each class, state and scope term (including ancestor
   * terms) contributes one specificity point. Lower specificity applies first;
   * declaration order breaks ties. The empty selector matches all contexts.
   * Apply after base styles/recipes and before explicit override modifiers. Selection
   * snapshots explicit context; there is no native tree/state subscription, CSS parser,
   * property inheritance or automatic scope discovery. Re-select on context change and
   * apply to the original node, not to the result of a previous selection.
   * Class/scope/state names are nonempty tokens without whitespace; each list/map is
   * bounded to 32 entries. Duplicate tokens are rejected.
   */
  define(rules: readonly UiCascadeRule[]): UiCascade;
}>;
