/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey } from './collection.js';
import type { UiCollectionActionOptions } from './collection-actions.js';
import type { UiActionRef } from './ui.js';

export type UiActionGroupItem = Readonly<{ id: UiCollectionKey; disabled?: boolean;
  readOnly?: boolean; onClick?: UiActionRef }>;
export type UiActionGroupEntry<T extends UiActionGroupItem> = Readonly<{
  item: T; key: T['id']; selected: boolean; disabled: boolean; readOnly: boolean;
  blocked: boolean; action: UiActionRef | null;
}>;
export type UiActionGroupFixedLayout = Readonly<{ width: number; height: number; minWidth: number;
  gap?: number; rowGap?: number; vertical?: boolean; justified?: boolean }>;
export type UiActionGroupRows<T extends UiActionGroupItem> = Readonly<{
  width: number; height: number; rows: readonly Readonly<{ width: number; y: number;
    items: readonly Readonly<{ entry: UiActionGroupEntry<T>; x: number; width: number }>[] }>[];
}>;
export declare const actionGroup: Readonly<{
  /** Detached display policy; missing actions cannot be activated. No native admission. */
  project<T extends UiActionGroupItem>(items: readonly T[], options?: UiCollectionActionOptions<NoInfer<T['id']>>): readonly UiActionGroupEntry<T>[];
  /** Bounded fixed-size compatibility placement; not native intrinsic wrap. */
  fixedRows<T extends UiActionGroupItem>(entries: readonly UiActionGroupEntry<T>[], layout: UiActionGroupFixedLayout,
    widthOf: (item: T) => number): UiActionGroupRows<T>;
}>;
