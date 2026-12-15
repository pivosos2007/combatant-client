/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiChoiceItem, UiChoiceDefinition, UiChoiceMode } from './choice.js';
import type { UiButtonDefinition, UiButtonPresentation, UiButtonSlot } from './control.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticScope, UiModifier } from './ui.js';
import type { UiVirtualCollectionProps, UiCollectionKey } from './collection.js';
import type { UiVirtualNavigationDeclaration } from './virtual-navigation.js';
import type { UiMenuOpeningOptions } from './menu.js';
import type { UiPortalOpening } from './ui.js';

type Selection<K extends UiCollectionKey, M extends UiChoiceMode> = M extends 'multiple' ? readonly K[] : K | null;

export type UiSelectProps<T extends UiChoiceItem, V extends boolean = false, M extends UiChoiceMode = 'single'> = {
  key: string;
  /** Eager items, or only the projected window for a virtual definition. Not iterated while closed. */
  items: readonly T[];
  /** Host selection, including keys outside the current filter or virtual window. */
  selected: Selection<T['id'], M>;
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
export type UiComboBoxProps<T extends UiChoiceItem, V extends boolean = false, M extends UiChoiceMode = 'single'> = UiSelectProps<T, V, M> & {
  /** Host label for the selection; may describe offscreen items. */
  selectedText: string;
  /** Exact host draft. No filtering, parsing or commit occurs in JS. */
  query: string;
  onFocus: UiActionRef;
};
type TriggerMotions = UiButtonDefinition<'toggle', Record<never, never>>['motions'];
type QueryMotions = UiButtonDefinition<'action', Record<never, never>>['motions'];
type VirtualId<V extends boolean> = V extends true ? { virtualId: string } : { virtualId?: never };
type ModeField<M extends UiChoiceMode> = M extends 'multiple' ? { mode: 'multiple' } : { mode?: 'single' };
type Definition<T extends UiChoiceItem, P extends object, V extends boolean, M extends UiChoiceMode> = VirtualId<V> & ModeField<M> & {
  triggerMotions?: TriggerMotions;
  optionMotions?: UiChoiceDefinition<T>['motions'];
  presentTrigger(props: Readonly<P>, scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
  presentOption: UiChoiceDefinition<T>['present'];
};
export type UiSelectDefinition<T extends UiChoiceItem, P extends object, V extends boolean, M extends UiChoiceMode = 'single'> =
  Definition<T, P & UiSelectProps<T, V, M>, V, M>;
export type UiComboBoxDefinition<T extends UiChoiceItem, P extends object, V extends boolean, M extends UiChoiceMode = 'single'> =
  Definition<T, P & UiComboBoxProps<T, V, M>, V, M> & {
    queryMotions?: QueryMotions;
    presentQuery(props: Readonly<P & UiComboBoxProps<T, V, M>>, scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
  };
export type UiSelectAnchorState<K extends UiCollectionKey = UiCollectionKey, M extends UiChoiceMode = 'single'> = Readonly<{
  selected: Selection<K, M>; open: boolean; disabled: boolean; readOnly: boolean; blocked: boolean; reducedMotion: boolean;
}>;
export type UiSelectAnchorInput<K extends UiCollectionKey = UiCollectionKey, M extends UiChoiceMode = 'single'> =
  Pick<UiSelectAnchorState<K, M>, 'selected' | 'open'> &
  Partial<Pick<UiSelectAnchorState<K, M>, 'disabled' | 'readOnly' | 'reducedMotion'>>;
export type UiSelectSurfaceProps<T extends UiChoiceItem, V extends boolean = false, M extends UiChoiceMode = 'single'> = Readonly<Pick<UiSelectProps<T, V, M>,
  'key' | 'items' | 'selected' | 'disabled' | 'readOnly' | 'reducedMotion' | 'optionsStyle'>>;
export type UiAnchoredSelect<T extends UiChoiceItem, P extends object, V extends boolean, M extends UiChoiceMode = 'single'> = Readonly<{
  /** Anchor is independently mounted; items are never rendered by this function. */
  Anchor: (props: P) => UiNode;
  /** Detached candidate surface. Rendering does not publish or open a Portal. */
  Surface: (props: UiSelectSurfaceProps<T, V, M>) => UiNode;
}> & (V extends true ? Readonly<{ navigation: UiVirtualNavigationDeclaration }> : Readonly<{ navigation?: never }>);
export declare const select: Readonly<{
  /** Detached multi-selection is copied and frozen; no change to the owner or open state. */
  anchorState<K extends UiCollectionKey>(input: UiSelectAnchorInput<K, 'multiple'>, mode: 'multiple'): UiSelectAnchorState<K, 'multiple'>;
  anchorState<K extends UiCollectionKey>(input: UiSelectAnchorInput<K>, mode?: 'single'): UiSelectAnchorState<K>;
  opening(width: number, height: number, options?: UiMenuOpeningOptions): UiPortalOpening;
  defineAnchored<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, true, 'multiple'>):
    UiAnchoredSelect<T, P & UiSelectProps<T, true, 'multiple'>, true, 'multiple'>;
  defineAnchored<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, false, 'multiple'>):
    UiAnchoredSelect<T, P & UiSelectProps<T, false, 'multiple'>, false, 'multiple'>;
  defineAnchored<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, true>):
    UiAnchoredSelect<T, P & UiSelectProps<T, true>, true>;
  defineAnchored<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, false>):
    UiAnchoredSelect<T, P & UiSelectProps<T, false>, false>;
  /** virtualId matches UiVirtualCollectionKeys on the host. No automatic filtering. */
  define<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, true, 'multiple'>):
    (props: P & UiSelectProps<T, true, 'multiple'>) => UiNode;
  define<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, false, 'multiple'>):
    (props: P & UiSelectProps<T, false, 'multiple'>) => UiNode;
  define<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, true>):
    (props: P & UiSelectProps<T, true>) => UiNode;
  define<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiSelectDefinition<T, P, false>):
    (props: P & UiSelectProps<T, false>) => UiNode;
}>;
export declare const comboBox: Readonly<{
  /** Detached multi-selection is copied and frozen; no change to the owner or open state. */
  anchorState<K extends UiCollectionKey>(input: UiSelectAnchorInput<K, 'multiple'>, mode: 'multiple'): UiSelectAnchorState<K, 'multiple'>;
  anchorState<K extends UiCollectionKey>(input: UiSelectAnchorInput<K>, mode?: 'single'): UiSelectAnchorState<K>;
  opening(width: number, height: number, options?: UiMenuOpeningOptions): UiPortalOpening;
  defineAnchored<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, true, 'multiple'>):
    UiAnchoredSelect<T, P & UiComboBoxProps<T, true, 'multiple'>, true, 'multiple'>;
  defineAnchored<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, false, 'multiple'>):
    UiAnchoredSelect<T, P & UiComboBoxProps<T, false, 'multiple'>, false, 'multiple'>;
  defineAnchored<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, true>):
    UiAnchoredSelect<T, P & UiComboBoxProps<T, true>, true>;
  defineAnchored<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, false>):
    UiAnchoredSelect<T, P & UiComboBoxProps<T, false>, false>;
  define<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, true, 'multiple'>):
    (props: P & UiComboBoxProps<T, true, 'multiple'>) => UiNode;
  define<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, false, 'multiple'>):
    (props: P & UiComboBoxProps<T, false, 'multiple'>) => UiNode;
  define<T extends UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, true>):
    (props: P & UiComboBoxProps<T, true>) => UiNode;
  define<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(id: string, definition: UiComboBoxDefinition<T, P, false>):
    (props: P & UiComboBoxProps<T, false>) => UiNode;
}>;
