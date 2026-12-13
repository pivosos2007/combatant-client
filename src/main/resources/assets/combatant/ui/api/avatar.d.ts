/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiChildInput, UiNode } from './ui.js';
import type { UiCollectionKey } from './collection.js';

export type UiAvatarSurfaceProps = Readonly<{
  key: string;
  size: number;
  background?: UiChildInput;
  content?: UiChildInput;
  overlay?: UiChildInput;
}>;
export type UiAvatarMember = Readonly<{ id: UiCollectionKey }>;
export type UiAvatarGroupProps<T extends UiAvatarMember, C> = Readonly<{
  key: string;
  items: readonly T[];
  size: number;
  overlap?: number;
  maxVisible?: number;
  context: C;
  label?: UiChildInput;
}>;
export declare const avatar: Readonly<{
  /** All layers must be decorative. Asset admission and input remain native. */
  surface(props: UiAvatarSurfaceProps): UiNode;
  /** Native overlap, stable keys, complete-snapshot validation and explicit overflow. */
  defineGroup<T extends UiAvatarMember, C = undefined>(id: string, definition: Readonly<{
    renderMember(item: T, key: T['id'], size: number, context: C): UiChildInput;
    renderOverflow(hidden: number, size: number, context: C): UiChildInput;
  }>): (props: UiAvatarGroupProps<T, C>) => UiNode;
}>;
