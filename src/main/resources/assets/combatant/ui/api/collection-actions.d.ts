/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey } from './collection.js';
import type { UiActionRef } from './ui.js';

export type UiCollectionActionItem = Readonly<{
  id: UiCollectionKey;
  disabled?: boolean;
  readOnly?: boolean;
  removable?: boolean;
  onSelect?: UiActionRef;
  onRemove?: UiActionRef;
}>;
export type UiCollectionActionOptions<K extends UiCollectionKey> = Readonly<{
  disabled?: boolean;
  readOnly?: boolean;
} & (
  | { selectionMode?: 'none'; selectedKeys?: readonly [] }
  | { selectionMode: 'single'; selectedKeys?: readonly [] | readonly [K] }
  | { selectionMode: 'multiple'; selectedKeys?: readonly K[] }
)>;
export type UiCollectionActionRow<T extends UiCollectionActionItem> = Readonly<{
  /** Original item reference. The projection does not own or freeze model data. */
  item: T;
  key: T['id'];
  selected: boolean;
  selectable: boolean;
  removable: boolean;
  disabled: boolean;
  readOnly: boolean;
  blocked: boolean;
  selectionAction: UiActionRef | null;
  removalAction: UiActionRef | null;
}>;
export declare const collectionActions: Readonly<{
  /** Controlled snapshot; selected keys may be absent from the supplied items.
   * Enabled selectable/removable items require their respective action references.
   * Neither the projection nor its references authorize native input. */
  project<T extends UiCollectionActionItem>(items: readonly T[],
    options?: UiCollectionActionOptions<NoInfer<T['id']>>): readonly UiCollectionActionRow<T>[];
}>;
