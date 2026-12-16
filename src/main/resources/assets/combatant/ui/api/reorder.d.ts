/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey, UiVirtualCollectionProps } from './collection.js';
import type { UiButtonDefinition, UiButtonPresentation, UiButtonSlot } from './control.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticComponent, UiSemanticScope } from './ui.js';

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
  selectionMode?: 'none';
  selectionMotions?: never;
  /** One normalized passive item presentation. */
  presentItem(item: Readonly<T>, context: C): UiNode;
  presentMove: UiButtonDefinition<'action', { item: Readonly<T>; direction: UiReorderDirection; context: C }>['present'];
  motions?: UiButtonDefinition<'action', Record<never, never>>['motions'];
};

export type UiReorderSelectionMode = 'single' | 'multiple';
export type UiSelectableReorderItem = UiReorderItem & Readonly<{ onSelect: UiActionRef }>;
export type UiReorderSelectionState = Readonly<{ selected: boolean; disabled: boolean; readOnly: boolean }>;
export type UiReorderSelectionProps<T extends UiSelectableReorderItem, M extends UiReorderSelectionMode> = Readonly<{
  /** Complete controlled selection; may contain keys outside the projected window. */
  selectedKeys: M extends 'single' ? readonly [] | readonly [T['id']] : readonly T['id'][];
}>;
export type UiSelectableReorderDefinition<T extends UiSelectableReorderItem, C, M extends UiReorderSelectionMode> =
  Omit<UiReorderDefinition<T, C>, 'presentItem' | 'selectionMode' | 'selectionMotions'> & {
    selectionMode: M;
    selectionMotions?: UiButtonDefinition<'radio', Record<never, never>>['motions'];
    /** Presentation of the independent selection button, with decorative descendants only. */
    presentItem(item: Readonly<T>, context: C, state: UiReorderSelectionState,
      scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
  };

export declare const reorder: Readonly<{
  define<M extends UiReorderSelectionMode, T extends UiSelectableReorderItem = UiSelectableReorderItem, C = undefined>(id: string,
    definition: UiSelectableReorderDefinition<T, C, M>): UiSemanticComponent<UiReorderProps<T, C> & UiReorderSelectionProps<T, M>, never>;
  define<T extends UiReorderItem = UiReorderItem, C = undefined>(id: string,
    definition: UiReorderDefinition<T, C>): UiSemanticComponent<UiReorderProps<T, C> & { selectedKeys?: never }, never>;
  /** Only the host-projected window is rendered; its boundaries do not determine availability. */
  virtual<M extends UiReorderSelectionMode, T extends UiSelectableReorderItem = UiSelectableReorderItem, C = undefined>(id: string,
    definition: UiSelectableReorderDefinition<T, C, M>): (props: UiVirtualReorderProps<T, C> & UiReorderSelectionProps<T, M>) => UiNode;
  virtual<T extends UiReorderItem = UiReorderItem, C = undefined>(id: string,
    definition: UiReorderDefinition<T, C>): (props: UiVirtualReorderProps<T, C> & { selectedKeys?: never }) => UiNode;
}>;
