/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey, UiVirtualCollectionProps } from './collection.js';
import type { UiButtonDefinition } from './control.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticComponent } from './ui.js';

export type UiReorderDirection = 'earlier' | 'later';
/** Both availability flags and native action references are supplied by the full source owner. */
export type UiReorderItem = Readonly<{
  id: UiCollectionKey;
  disabled?: boolean;
  canMoveEarlier: boolean;
  canMoveLater: boolean;
  onMoveEarlier: UiActionRef;
  onMoveLater: UiActionRef;
}>;

type Context<C> = [C] extends [undefined] ? { context?: C } : { context: C };
type Flags = { disabled?: boolean; readOnly?: boolean; reducedMotion?: boolean };
export type UiReorderProps<T extends UiReorderItem, C = undefined> = Flags & Context<C> & {
  key: string;
  items: readonly T[];
  style?: UiInlineStyle;
  class?: string;
};
export type UiVirtualReorderProps<T extends UiReorderItem, C = undefined> =
  Omit<UiVirtualCollectionProps<T>, 'context'> & Flags & Context<C>;

export type UiReorderDefinition<T extends UiReorderItem, C = undefined> = {
  /** One normalized passive item presentation. */
  presentItem(item: Readonly<T>, context: C): UiNode;
  presentMove: UiButtonDefinition<'action', { item: Readonly<T>; direction: UiReorderDirection; context: C }>['present'];
  motions?: UiButtonDefinition<'action', Record<never, never>>['motions'];
};

export declare const reorder: Readonly<{
  define<T extends UiReorderItem = UiReorderItem, C = undefined>(id: string,
    definition: UiReorderDefinition<T, C>): UiSemanticComponent<UiReorderProps<T, C>, never>;
  /** Only the host-projected window is rendered; its boundaries do not determine availability. */
  virtual<T extends UiReorderItem = UiReorderItem, C = undefined>(id: string,
    definition: UiReorderDefinition<T, C>): (props: UiVirtualReorderProps<T, C>) => UiNode;
}>;
