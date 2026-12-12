/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiButtonDefinition, UiButtonPresentation, UiButtonSlot, UiValueControlProps } from './control.js';
import type { UiActionRef, UiInlineStyle, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';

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
  define<P extends object = Record<never, never>>(id: string, definition: UiTextFieldDefinition<P>):
    UiSemanticComponent<P & UiTextFieldProps, UiButtonSlot>;
}>;
export declare const searchField: Readonly<{
  define<P extends object = Record<never, never>>(id: string, definition: UiSearchFieldDefinition<P>):
    UiSemanticComponent<P & UiSearchFieldProps, UiButtonSlot>;
}>;
