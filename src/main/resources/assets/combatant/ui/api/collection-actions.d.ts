/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey } from './collection.js';
import type { UiActionRef } from './ui.js';
import type { UiActionGroupEntry, UiActionGroupItem } from './action-group.js';

/** Host-supplied item identity, display policy and optional lexical action references. */
export type UiCollectionActionItem = Readonly<{
  id: UiCollectionKey;
  disabled?: boolean;
  readOnly?: boolean;
  removable?: boolean;
  onSelect?: UiActionRef;
  onRemove?: UiActionRef;
}>;
/** Controlled selection; keys are unique and may refer to items outside the supplied window.
 * Group-wide disabled/read-only flags combine with, rather than override, item flags. */
export type UiCollectionActionOptions<K extends UiCollectionKey> = Readonly<{
  disabled?: boolean;
  readOnly?: boolean;
} & (
  | { selectionMode?: 'none'; selectedKeys?: readonly [] }
  | { selectionMode: 'single'; selectedKeys?: readonly [] | readonly [K] }
  | { selectionMode: 'multiple'; selectedKeys?: readonly K[] }
)>;
/** Frozen projection of one item; selection and eligibility for actions are independent. */
export type UiCollectionActionRow<T extends UiCollectionActionItem> = Readonly<{
  /** Original item reference. The projection does not own or freeze model data. */
  item: T;
  key: T['id'];
  /** Membership in the supplied selection, even when blocked. */
  selected: boolean;
  /** Whether the group uses single or multiple selection, not whether activation is admitted. */
  selectable: boolean;
  /** The item's authored removal policy, even when blocked. */
  removable: boolean;
  disabled: boolean;
  readOnly: boolean;
  /** Effective disabled or read-only policy. */
  blocked: boolean;
  /** Null when blocked or selection mode is none. */
  selectionAction: UiActionRef | null;
  /** Null when blocked or the item is not removable. */
  removalAction: UiActionRef | null;
}>;
/** @internal Shared indexed projection used by actionGroup.project. */
export declare function projectActionGroup<T extends UiActionGroupItem>(items: readonly T[],
  options?: UiCollectionActionOptions<NoInfer<T['id']>>): readonly UiActionGroupEntry<T>[];

/** Controlled collection selection and independent removal policy. */
export declare const collectionActions: Readonly<{
  /**
   * Validates the entire supplied snapshot and returns frozen rows in array-index order.
   * Original item references are retained; selection is not mutated. Neither the projection
   * nor its references authorize native input.
   * @param items - Items with distinct collection keys; invalid rows reject the entire call.
   * @param options - Selection and group-wide blocking policy. Selected keys may be absent from items.
   * @returns Frozen presentation rows; unblocked selectable/removable items require the corresponding action.
   * @throws TypeError if options, keys, flags or required action references are invalid.
   */
  project<T extends UiCollectionActionItem>(items: readonly T[],
    options?: UiCollectionActionOptions<NoInfer<T['id']>>): readonly UiCollectionActionRow<T>[];
}>;
