/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiChoiceItem, UiChoiceDefinition } from './choice.js';
import type { UiButtonDefinition, UiButtonPresentation, UiButtonSlot } from './control.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticScope, UiModifier } from './ui.js';
import type { UiVirtualCollectionProps } from './collection.js';

export type UiSelectProps<T extends UiChoiceItem, V extends boolean = false> = {
  key: string;
  /** Eager items, or only the projected window for a virtual definition. Not iterated while closed. */
  items: readonly T[];
  selected: T['id'] | null;
  open: boolean;
  onToggle: UiActionRef;
  disabled?: boolean;
  readOnly?: boolean;
  reducedMotion?: boolean;
  style?: UiInlineStyle;
  class?: string;
  optionsStyle?: V extends true ? UiVirtualCollectionProps<T>['style'] : UiInlineStyle;
  modifiers?: readonly UiModifier[];
  children?: never;
  slots?: never;
};
export type UiComboBoxProps<T extends UiChoiceItem, V extends boolean = false> = UiSelectProps<T, V> & {
  /** Host label for the selected value; may describe an offscreen item. */
  selectedText: string;
  /** Exact host draft. No filtering, parsing or commit occurs in JS. */
  query: string;
  onFocus: UiActionRef;
};
type TriggerMotions = UiButtonDefinition<'toggle', Record<never, never>>['motions'];
type QueryMotions = UiButtonDefinition<'action', Record<never, never>>['motions'];
type VirtualId<V extends boolean> = V extends true ? { virtualId: string } : { virtualId?: never };
type Definition<T extends UiChoiceItem, P extends object, V extends boolean> = VirtualId<V> & {
  triggerMotions?: TriggerMotions;
  optionMotions?: UiChoiceDefinition<T>['motions'];
  presentTrigger(props: Readonly<P>, scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
  presentOption: UiChoiceDefinition<T>['present'];
};
export type UiSelectDefinition<T extends UiChoiceItem, P extends object, V extends boolean> =
  Definition<T, P & UiSelectProps<T, V>, V>;
export type UiComboBoxDefinition<T extends UiChoiceItem, P extends object, V extends boolean> =
  Definition<T, P & UiComboBoxProps<T, V>, V> & {
    queryMotions?: QueryMotions;
    presentQuery(props: Readonly<P & UiComboBoxProps<T, V>>, scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
  };
export declare const select: Readonly<{
  /** virtualId matches UiVirtualCollectionKeys on the host. No portal or automatic filtering. */
  define<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, true>):
    (props: P & UiSelectProps<T, true>) => UiNode;
  define<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, false>):
    (props: P & UiSelectProps<T, false>) => UiNode;
}>;
export declare const comboBox: Readonly<{
  define<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, true>):
    (props: P & UiComboBoxProps<T, true>) => UiNode;
  define<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, false>):
    (props: P & UiComboBoxProps<T, false>) => UiNode;
}>;
