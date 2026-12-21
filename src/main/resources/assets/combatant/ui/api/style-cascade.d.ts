/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier, UiNodeType } from './ui.js';
import type { UiThemeReference, UiThemeScope, UiThemeValue } from './theme.js';

/** Complete caller-supplied logical size, in native binary32 precision. */
export type UiCascadeSize = Readonly<{ width: number; height: number }>;
/** At least one finite bound; inclusive minimum, exclusive maximum. */
export type UiCascadeSizePredicate = Readonly<{
  minWidth?: number; maxWidth?: number; minHeight?: number; maxHeight?: number;
} & ({ minWidth: number } | { maxWidth: number } | { minHeight: number } | { maxHeight: number })>;

/** Conjunction of terms against one context. Omitted terms impose no requirement. */
export type UiCascadeSimpleSelector = Readonly<{
  /** Canonical native node kind; matches only an explicit equal type observation. */
  type?: UiNodeType;
  /** Up to 32 distinct whitespace-free class tokens, all required. */
  classes?: readonly string[];
  /** Missing observations match neither true nor false. */
  states?: Readonly<Record<string, boolean>>;
  /** Required effective scope token. */
  scope?: string;
  /** Optional size filter, with no specificity contribution. Unknown size does not match. */
  size?: UiCascadeSizePredicate;
}>;
/** Self selector with independent nearest-parent and any-ancestor constraints. */
export type UiCascadeSelector = UiCascadeSimpleSelector & Readonly<{
  /** Matches only the first (nearest) supplied ancestor. If both parent and ancestor
   * are specified, both requirements must match; they may match the same context. */
  parent?: UiCascadeSimpleSelector;
  /** Matches any single supplied ancestor, never a combination of different ancestors. */
  ancestor?: UiCascadeSimpleSelector;
}>;
/** Caller-supplied observation of one node; no automatic native inspection. */
export type UiCascadeContextEntry = Readonly<{
  /** Omit if unknown; unknown never satisfies a type term. */
  type?: UiNodeType;
  classes?: readonly string[];
  states?: Readonly<Record<string, boolean>>;
  /** Effective scope names supplied by the caller, including inherited scopes if desired. */
  scopes?: readonly string[];
  /** Explicit available-size snapshot; no measurement or native subscription. */
  size?: UiCascadeSize;
}>;
/** Self observation and optional structural chain for one selection. */
export type UiCascadeContext = UiCascadeContextEntry & Readonly<{
  /** At most 64 explicit ancestor snapshots, nearest parent first. The current node is not an ancestor. */
  ancestors?: readonly UiCascadeContextEntry[];
}>;
/** Style layer whose leaf values may also be built-in theme token references. */
export type UiCascadeStyle<T = UiInlineStyle> =
  T extends UiThemeReference<infer R> ? R
  : T extends readonly (infer U)[] ? readonly UiCascadeStyle<U>[]
  : T extends object ? { readonly [K in keyof T]?: UiCascadeStyle<T[K]> | UiThemeReference<UiThemeValue> }
  : T | UiThemeReference<UiThemeValue>;
/** One selector and one style layer, compiled through the canonical style modifier. */
export type UiCascadeRule = Readonly<{ when: UiCascadeSelector; style: UiCascadeStyle }>;
/** Optional immutable theme scope used to resolve token references in every rule style. */
export type UiCascadeOptions = Readonly<{ theme?: UiThemeScope }>;
/** Fixed type/class/scope and ancestor snapshot. Current-node states and size are passed separately. */
export type UiPreparedCascadeContext = Readonly<Omit<UiCascadeContext, 'states' | 'size'> & { states?: never; size?: never }>;
/** Selects from captured structural eligibility. Omitted states and size are unknown;
 * malformed observations throw before changing the cached selection. */
export type UiPreparedCascade = (states?: Readonly<Record<string, boolean>>, size?: UiCascadeSize) => UiModifier;
/** Resolver for an immutable compiled rule set. */
export type UiCascade = {
  /** Returns a modifier for the supplied snapshot, or an identity modifier if no rule matches.
   * Apply to the original node; the context must describe the intended target.
   * @throws TypeError for malformed contexts
   * @throws RangeError for exceeded bounds
   */
  (context?: UiCascadeContext): UiModifier;
  /** Captures type, classes, scopes and complete ancestor observations once. Reprepare when
   * any of those change. Each call supplies the complete current-node state observation and optional size;
   * omitted states and size are unknown. Reuses the last modifier when matching rules are unchanged.
   * Previously returned modifiers remain valid and independent of later selections. */
  prepare(context?: UiPreparedCascadeContext): UiPreparedCascade;
};

export declare const styleCascade: Readonly<{
  /**
   * Compiles up to 256 rules. Each class, state and scope term (including ancestor
   * and direct-parent terms) contributes one primary specificity point. Each native type term
   * contributes one secondary point. Compare primary rank first, then secondary;
   * size filters do not affect specificity. Lower ranks apply first; declaration order breaks ties. The empty selector
   * matches all contexts. Missing type observations never match a type term.
   * Apply after base styles/recipes and before explicit override modifiers. Selection
   * snapshots explicit context; there is no native tree/state subscription, CSS parser,
   * property inheritance or automatic scope discovery. Re-select on context change and
   * apply to the original node, not to the result of a previous selection.
   * Class/scope/state names are nonempty tokens without whitespace; each list/map is
   * bounded to 32 entries. Duplicate tokens are rejected.
   * @param rules selector/style pairs in tie-breaking order
   * @returns a reusable resolver; subsequent edits to rules do not change it
   * @throws TypeError for invalid selectors or style declarations
   * @throws RangeError for exceeded bounds
   */
  define(rules: readonly UiCascadeRule[], options?: UiCascadeOptions): UiCascade;
}>;
