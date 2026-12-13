/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiActionRef } from './ui.js';
import type { UiActionGroupItem } from './action-group.js';

export type UiTreeViewItem<P extends object = Record<never, never>> = UiActionGroupItem & Readonly<P> & Readonly<{
  children?: readonly UiTreeViewItem<P>[]; onToggle?: UiActionRef;
}>;
export type UiTreeViewEntry<T extends UiActionGroupItem> = Readonly<{
  item: T; key: T['id']; depth: number; expandable: boolean; open: boolean; visible: boolean;
  selected: boolean; selectBlocked: boolean; selectAction: UiActionRef | null;
  toggleBlocked: boolean; toggleAction: UiActionRef | null;
}>;
export type UiTreeViewOptions<T extends UiActionGroupItem> = Readonly<{
  expandedKeys?: readonly NoInfer<T['id']>[]; selected?: NoInfer<T['id']> | null;
  disabled?: boolean; readOnly?: boolean;
  selectAction?: (item: T, key: T['id']) => UiActionRef | undefined;
  toggleAction?: (item: T, key: T['id']) => UiActionRef | undefined;
}>;
export declare const collectionView: Readonly<{
  /** Full eager tree snapshot, including closed descendants marked invisible.
   * Use native collection.virtualTree for owner-provided virtual windows. */
  tree<T extends UiActionGroupItem & Readonly<{ children?: readonly T[]; onToggle?: UiActionRef }>>(
    items: readonly T[], options?: UiTreeViewOptions<T>): readonly UiTreeViewEntry<T>[];
}>;
