/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey } from './collection.js';
import type { UiCollectionActionOptions } from './collection-actions.js';
import type { UiActionRef } from './ui.js';

/** Controlled item with an optional activation reference. An omitted onClick forces read-only policy. */
export type UiActionGroupItem = Readonly<{ id: UiCollectionKey; disabled?: boolean;
  readOnly?: boolean; onClick?: UiActionRef }>;
/** Frozen read-side entry; item is the original reference, not an owned or frozen copy.
 * Selection is independent of blocking; action is null exactly when blocked. */
export type UiActionGroupEntry<T extends UiActionGroupItem> = Readonly<{
  item: T; key: T['id']; selected: boolean; disabled: boolean; readOnly: boolean;
  blocked: boolean; action: UiActionRef | null;
}>;
/** Logical UI extents; width, height and minWidth must be positive after binary32 rounding.
 * gap and rowGap are nonnegative; rowGap defaults to gap. Vertical mode takes precedence over justified. */
export type UiActionGroupFixedLayout = Readonly<{ width: number; height: number; minWidth: number;
  gap?: number; rowGap?: number; vertical?: boolean; justified?: boolean }>;
/** Frozen placement with group-relative row y offsets and row-relative cell x offsets.
 * Rows retain original projected entries. Empty groups reserve one row height. */
export type UiActionGroupRows<T extends UiActionGroupItem> = Readonly<{
  width: number; height: number; rows: readonly Readonly<{ width: number; y: number;
    items: readonly Readonly<{ entry: UiActionGroupEntry<T>; x: number; width: number }>[] }>[];
}>;
/** Read-side group policy and fixed-size compatibility placement, independent of native activation. */
export declare const actionGroup: Readonly<{
  /**
   * Resolves one entry per item in array-index order without mutating model data.
   * Missing actions are read-only; an unblocked explicit action remains available even in selection mode none.
   * @param items - Item snapshot with distinct collection keys.
   * @param options - Controlled selection and group-wide policy; absent selected keys are allowed.
   * @returns Frozen entries preserving original item references and selection membership.
   * @throws TypeError if options, keys, flags or supplied action references are invalid.
   */
  project<T extends UiActionGroupItem>(items: readonly T[], options?: UiCollectionActionOptions<NoInfer<T['id']>>): readonly UiActionGroupEntry<T>[];
  /**
   * Computes fixed-height rows without native intrinsic measurement or reparenting nodes.
   * @param entries - Stable projected entries in display order.
   * @param layout - Fixed logical dimensions and spacing policy.
   * @param widthOf - Preferred positive item width; called only for non-vertical, non-justified layout.
   * @returns Frozen placement; total height excludes the trailing gap.
   * @throws TypeError if dimensions, flags or callback are invalid.
   * @throws RangeError if a finite positive cell cannot be allocated.
   */
  fixedRows<T extends UiActionGroupItem>(entries: readonly UiActionGroupEntry<T>[], layout: UiActionGroupFixedLayout,
    widthOf: (item: T) => number): UiActionGroupRows<T>;
}>;
