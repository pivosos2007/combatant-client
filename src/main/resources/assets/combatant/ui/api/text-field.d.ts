/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiButtonDefinition, UiButtonPresentation, UiButtonSlot, UiValueControlProps } from './control.js';
import type { UiActionRef, UiInlineStyle, UiInt64, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';
import type { UiSettingEditResult } from './setting-control.js';

type UiNativeTextEditorActiveFields = Readonly<{
  textRevision: UiInt64;
  shapeRevision: UiInt64;
  compositionRevision: UiInt64;
  sourceRevision: UiInt64;
  /** Logical UTF-16 offsets; never pixel positions or grapheme indices. */
  anchor: number;
  caret: number;
  composing: boolean;
  dirty: boolean;
  canUndo: boolean;
  canRedo: boolean;
  leadingAffinity: boolean;
}>;
type UiNativeTextEditorRedactedFields = {
  readonly [K in keyof UiNativeTextEditorActiveFields]?: never;
};
/**
 * Exact text-free projection from UiScriptTextEditorState.mount(...). Read from the
 * current tracked source; available refers to the editor lease, not model permissions.
 * A retired source publishes no snapshot. An absent lease has no generation or result;
 * a terminal lease has no selection/revision fields. Text, preedit and glyph geometry
 * stay on the native owner thread. These fields confer no input or write capability.
 */
export type UiNativeTextEditorState =
  | (Readonly<{ available: false; editing: false; generation?: never; result?: never }>
      & UiNativeTextEditorRedactedFields)
  | (Readonly<{ available: true; editing: false; generation: UiInt64; result?: UiSettingEditResult }>
      & UiNativeTextEditorRedactedFields)
  | (Readonly<{ available: true; editing: true; generation: UiInt64; result?: UiSettingEditResult }>
      & UiNativeTextEditorActiveFields);

export type UiTextControlProps<T> = UiValueControlProps<T> & {
  /** Exact host draft, independent of the authoritative value. */
  text: string;
  onFocus: UiActionRef;
};
export type UiTextFieldProps = UiTextControlProps<string> & {
  onClick?: never;
  onSecondaryClick?: never;
  onAuxiliaryClick?: never;
};
/** Native editor chrome; the host separately admits the text paint target and focus action.
 * No value, draft, clipboard data or preedit is required by this contract. */
export type UiNativeTextFieldProps = {
  editor: UiNativeTextEditorState | null;
  onFocus: UiActionRef;
  disabled?: boolean;
  readOnly?: boolean;
  reducedMotion?: boolean;
  value?: never;
  text?: never;
  onClick?: never;
  onSecondaryClick?: never;
  onAuxiliaryClick?: never;
};
export type UiSearchFieldProps = UiTextFieldProps & {
  onClear: UiActionRef;
  canClear: boolean;
  style?: UiInlineStyle;
  class?: string;
};
type Motions = UiButtonDefinition<'action', Record<never, never>>['motions'];
export type UiTextFieldDefinition<P extends object> = {
  motions?: Motions;
  /** disabled includes read-only. Children and slots belong to the focus region. */
  present(props: Readonly<P & UiTextFieldProps & UiSemanticOptions<UiButtonSlot>>,
    scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
};
export type UiNativeTextFieldDefinition<P extends object> = {
  motions?: Motions;
  present(props: Readonly<P & UiNativeTextFieldProps & UiSemanticOptions<UiButtonSlot>>,
    scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
};
export type UiSearchFieldDefinition<P extends object> = {
  motions?: Motions;
  clearMotions?: Motions;
  /** Original host flags; native focus/clear blocking is applied by the family. */
  present(props: Readonly<P & UiSearchFieldProps & UiSemanticOptions<UiButtonSlot>>,
    scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
  presentClear(props: Readonly<P & UiSearchFieldProps>): UiButtonPresentation;
};
/** Ordered UTF-16 offsets into the exact supplied draft, not grapheme indices. */
export type UiTextSelection = Readonly<{ start: number; end: number }>;
export declare const textField: Readonly<{
  /** Complete replacement proposal; invalid offsets, split surrogate pairs, malformed Unicode
   * and results beyond maxUnits (0–65536, default 65536) return null. No caret or IME policy. */
  replaceSelection(text: string, selection: UiTextSelection, insertion: string, maxUnits?: number): string | null;
  /** Copies only validated text-free fields. A retired source is null; inactive fields are redacted.
   * Reads do not grant focus or model write permission. */
  readEditorState(source: unknown): UiNativeTextEditorState | null;
  /** One native activation owner; does not mount a text editor, register a paint target or
   * handle caret/IME/clipboard. Availability describes the editor lease, not focus permission. */
  defineNative<P extends object = Record<never, never>>(id: string, definition: UiNativeTextFieldDefinition<P>):
    UiSemanticComponent<P & UiNativeTextFieldProps, UiButtonSlot>;
  define<P extends object = Record<never, never>>(id: string, definition: UiTextFieldDefinition<P>):
    UiSemanticComponent<P & UiTextFieldProps, UiButtonSlot>;
}>;
export declare const searchField: Readonly<{
  define<P extends object = Record<never, never>>(id: string, definition: UiSearchFieldDefinition<P>):
    UiSemanticComponent<P & UiSearchFieldProps, UiButtonSlot>;
}>;
