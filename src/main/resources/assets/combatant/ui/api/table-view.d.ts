/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey, UiVirtualTable } from './collection.js';
import type { UiActionRef, UiNode } from './ui.js';
import type { UiActionGroupItem, UiActionGroupEntry } from './action-group.js';
import type { UiCollectionActionOptions } from './collection-actions.js';

export type UiTableViewColumn = Readonly<{ id: UiCollectionKey; weight?: number; sortable?: boolean; onSort?: UiActionRef }>;
export type UiTableViewSort<K extends UiCollectionKey> = Readonly<{ column: K; direction: 'asc' | 'desc' }>;
export type UiTableViewTracks<T extends UiTableViewColumn> = Readonly<{ width: number; leadingWidth: number;
  widths: readonly number[]; tracks: readonly Readonly<{ item: T; key: T['id']; width: number;
    sortable: boolean; direction: 'asc' | 'desc' | null; action: UiActionRef | null }>[] }>;
export type UiTableViewSummary = Readonly<{ scope: 'window' | 'complete'; eligible: number; selected: number;
  state: 'none' | 'mixed' | 'all'; action: UiActionRef | null }>;
export type UiTableViewFrame<T, C> = Readonly<{ key: string; contentKey?: string; headerKey?: string; bodyKey?: string;
  viewportWidth: number; viewportHeight: number; headerHeight?: number; widths?: readonly number[];
  items: readonly T[]; scrollbar?: boolean; smoothScroll?: boolean }> &
  ([C] extends [undefined] ? { context?: C } : { context: C });
export declare const tableView: Readonly<{
  columns<T extends UiTableViewColumn>(items: readonly T[], options: { width: number; leadingWidth?: number;
    sort?: UiTableViewSort<NoInfer<T['id']>> | null; disabled?: boolean; readOnly?: boolean }): UiTableViewTracks<T>;
  rows<T extends UiActionGroupItem>(items: readonly T[], options?: UiCollectionActionOptions<NoInfer<T['id']>> & {
    scope?: 'window' | 'complete'; onSelectAll?: UiActionRef }): Readonly<{
      entries: readonly UiActionGroupEntry<T>[]; summary: UiTableViewSummary }>;
  /** Mount a native window only. Header height fixes the header extent and reserves the remaining body viewport. */
  virtualFrame<T, C = undefined>(table: UiVirtualTable<T, C>, frame: UiTableViewFrame<T, C>): UiNode;
}>;
