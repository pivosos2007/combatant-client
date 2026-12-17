/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiGridProfile } from './layout.js';
import type { UiModifier } from './ui.js';

type Matrix = readonly (readonly string[])[];
/** Track templates must have exactly the declared axis count; omitted columns are 1fr,
 * omitted rows are auto. Neither null nor none is an area template. */
export type UiGridAreaProfile = Readonly<Omit<UiGridProfile, 'columns' | 'rows'> & {
  columns?: NonNullable<UiGridProfile['columns']>;
  rows?: NonNullable<UiGridProfile['rows']>;
}>;
declare const planIdentity: unique symbol;
/** Detached immutable placement plan. Apply the container and item modifiers to original nodes,
 * using direct grid children and at most one intended child per named area. Native layout owns
 * actual measure/arrange; the plan does not enforce child ownership or acquire geometry. */
export type UiGridAreaPlan<Name extends string = string> = Readonly<{
  [planIdentity]: Name;
  names: readonly Name[];
  rowCount: number;
  columnCount: number;
  container: UiModifier;
  /** Returns a cached explicit zero-based native row/column and span modifier. */
  item(name: Name): UiModifier;
}>;
/** Inclusive minimum, exclusive maximum, at native binary32 precision. At least one bound. */
export type UiGridAreaRule<Name extends string> = Readonly<{
  plan: UiGridAreaPlan<Name>;
  minWidth?: number; maxWidth?: number; minHeight?: number; maxHeight?: number;
} & ({ minWidth: number } | { maxWidth: number } | { minHeight: number } | { maxHeight: number })>;
export declare const gridAreas: Readonly<{
  /** Compile a dense 1..256 by 1..256 matrix. Names are ASCII identifiers (1..128 characters),
   * dot is unnamed, and all cells of each name must fill a single rectangle.
   * @throws TypeError or RangeError for invalid declarations and track counts. */
  define<const M extends Matrix>(matrix: M, profile?: UiGridAreaProfile): UiGridAreaPlan<Exclude<M[number][number], '.'>>;
  /** First matching rule, or base. Every alternate must contain exactly the same names
   * (runtime checked). Reuses plan identities and does not create, measure or move native nodes.
   * Both available extents are supplied by the caller; actual geometry subscription is separate. */
  adaptive<Name extends string>(base: UiGridAreaPlan<Name>, rules: readonly UiGridAreaRule<NoInfer<Name>>[]):
    (availableWidth: number, availableHeight: number) => UiGridAreaPlan<Name>;
}>;
