/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionActionItem, UiCollectionActionOptions, UiCollectionActionRow } from './collection-actions.js';
import type { UiButtonDefinition, UiButtonPresentation } from './control.js';
import type { UiNativeTextFieldDefinition, UiNativeTextFieldProps } from './text-field.js';
import type { UiActionRef, UiInlineStyle, UiSemanticComponent } from './ui.js';

/** Borrowed item payload, stable collection identity and host-defined actions. */
export type UiTagItem = UiCollectionActionItem;

/** Eager native flow of tags (maximum 1024); collection selection/removal policy is controlled by the owner. */
export type UiTagGroupProps<T extends UiTagItem> = UiCollectionActionOptions<NoInfer<T['id']>> & {
  items: readonly T[];
  direction?: 'row' | 'column';
  reducedMotion?: boolean;
  style?: UiInlineStyle;
  class?: string;
  children?: never;
  slots?: never;
};

/** Cold presentation definition. All callbacks receive a frozen projected row and borrowed read-only payload. */
export type UiTagGroupDefinition<T extends UiTagItem> = {
  selectionMotions?: UiButtonDefinition<'toggle', Record<never, never>>['motions'];
  removalMotions?: UiButtonDefinition<'action', Record<never, never>>['motions'];
  /** The label is a native toggle when selection is applicable and a reference was supplied; otherwise passive. */
  presentTag(row: UiCollectionActionRow<T>): UiButtonPresentation;
  /** Mounted only for removable items; missing blocked action references produce passive decoration. */
  presentRemove(row: UiCollectionActionRow<T>): UiButtonPresentation;
  /** Optional style for the passive row containing the independent label and removal roots. */
  itemStyle?(row: UiCollectionActionRow<T>): UiInlineStyle;
};

/** Owner-admitted native editor chrome and an independent add activation. No draft or token parser is exposed. */
export type UiTagInputProps<T extends UiTagItem> = UiTagGroupProps<T> & UiNativeTextFieldProps & {
  tagsStyle?: UiInlineStyle;
  /** Authoritative add eligibility, independent of editor lease availability. */
  canAdd: boolean;
  /** Native action reference retained while blocked. */
  onAdd: UiActionRef;
};

type UiAddPresentation = { canAdd: boolean; readOnly: boolean };
export type UiTagInputDefinition<T extends UiTagItem> = UiTagGroupDefinition<T> & {
  editorMotions?: UiNativeTextFieldDefinition<Record<never, never>>['motions'];
  presentEditor: UiNativeTextFieldDefinition<Record<never, never>>['present'];
  addMotions?: UiButtonDefinition<'action', UiAddPresentation>['motions'];
  /** Receives the native button's effective disabled state and the host's canAdd/readOnly flags. */
  presentAdd: UiButtonDefinition<'action', UiAddPresentation>['present'];
};

export declare const tagGroup: Readonly<{
  /**
   * Builds a bounded controlled tag group using native row/column arrangement.
   * Keys retain identity across reorder while action presence and native type stay compatible.
   * Does not perform text editing, wrap measurement, focus traversal or host mutation.
   */
  define<T extends UiTagItem = UiTagItem>(id: string, definition: UiTagGroupDefinition<T>):
    UiSemanticComponent<UiTagGroupProps<T>, never>;
}>;

export declare const tagInput: Readonly<{
  /**
   * Composes the same tag group, native text-free focus presentation and add button under
   * one passive root. Editor paint, text/IME, tokenization and model receipts must be admitted by the host.
   */
  defineNative<T extends UiTagItem = UiTagItem>(id: string, definition: UiTagInputDefinition<T>):
    UiSemanticComponent<UiTagInputProps<T>, never>;
}>;
