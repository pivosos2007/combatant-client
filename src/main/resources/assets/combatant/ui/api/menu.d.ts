/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey } from './collection.js';
import type { UiCollectionActionOptions } from './collection-actions.js';
import type { UiActionRef, UiPortalOpening, UiPortalOptions } from './ui.js';

export type UiMenuItem<K extends UiCollectionKey = UiCollectionKey> = Readonly<{
  id: K; type?: 'item'; disabled?: boolean; readOnly?: boolean; onClick?: UiActionRef;
}> | Readonly<{ id: K; type: 'header' | 'separator'; disabled?: never; readOnly?: never; onClick?: never }>;
export type UiMenuEntry<T extends UiMenuItem> = Readonly<{
  kind: 'item' | 'header' | 'separator'; item: T; key: T['id']; selected: boolean;
  focused: boolean; disabled: boolean; readOnly: boolean; blocked: boolean; action: UiActionRef | null;
}>;
export type UiMenuOptions<K extends UiCollectionKey> = UiCollectionActionOptions<K> & Readonly<{ focusKey?: K | null }>;
export type UiMenuOpeningOptions = Omit<UiPortalOptions, 'width' | 'height' | 'mode'> &
  Readonly<{ width?: never; height?: never; mode?: never }>;
export declare const menu: Readonly<{
  /** Detached owner snapshot, no focus admission or selection mutation. */
  project<T extends UiMenuItem>(items: readonly T[], options?: UiMenuOptions<NoInfer<T['id']>>): readonly UiMenuEntry<T>[];
  /** Non-modal rectangular-anchor opening declaration. Native owner admits it. */
  opening(width: number, height: number, options?: UiMenuOpeningOptions): UiPortalOpening;
}>;
