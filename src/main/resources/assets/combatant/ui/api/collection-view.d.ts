/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiActionRef, UiChildInput, UiInlineStyle, UiModifier, UiNode } from './ui.js';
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
/** Count of the full current source (after host filtering), never the projected window. */
export type UiCollectionSourceState = Readonly<{ phase: 'ready'; totalCount: number }> |
  Readonly<{ phase: 'loading' | 'failed' | 'unavailable'; totalCount?: never }>;
export type UiCollectionStatus = 'empty' | 'loading' | 'failed' | 'unavailable';
export type UiCollectionFrameProps = Readonly<{
  key: string;
  source: UiCollectionSourceState;
  /** One stable keyed root (including a native virtual owner or table frame). */
  children: UiNode;
  style?: UiInlineStyle;
  class?: string;
  modifiers?: readonly UiModifier[];
  slots?: never;
}>;
export type UiCollectionFrameDefinition = Readonly<{
  /** Only passive decoration. Native content remains mounted and keeps its input policy. */
  presentStatus(status: UiCollectionStatus): UiChildInput;
}>;
export declare const collectionView: Readonly<{
  /**
   * Optional status chrome is an absolute sibling, never an indexed row or a replacement for content.
   * The frame does not attach a virtual index, change its viewport extent, redact retained content,
   * block input, or infer readiness from visible rows. Supply admitted content and source state
   * from the same owner publication. Mount the native viewport under this frame from bootstrap.
   */
  defineFrame(id: string, definition: UiCollectionFrameDefinition): (props: UiCollectionFrameProps) => UiNode;
  /** Full eager tree snapshot, including closed descendants marked invisible.
   * Use native collection.virtualTree for owner-provided virtual windows. */
  tree<T extends UiActionGroupItem & Readonly<{ children?: readonly T[]; onToggle?: UiActionRef }>>(
    items: readonly T[], options?: UiTreeViewOptions<T>): readonly UiTreeViewEntry<T>[];
}>;
