/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiButtonDefinition, UiButtonPresentation, UiValueControlProps } from './control.js';
import type { UiTextControlProps } from './text-field.js';
import type { UiSettingCallbackProps, UiSettingFocusedInputProps, UiSettingFocusedCommand,
  UiSettingScalarApply, UiSettingScalarPreview, UiSettingWireScalarMap } from './setting-control.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';

export type UiStepperSlot = 'leading' | 'label' | 'trailing';
export type UiStepperDirection = 'increment' | 'decrement';
/** Finite binary64 display value; null denotes unset. */
export type UiStepperProps = UiValueControlProps<number | null> & {
  canIncrement: boolean;
  canDecrement: boolean;
  onIncrement: UiActionRef;
  onDecrement: UiActionRef;
  style?: UiInlineStyle;
  class?: string;
};
type UiStepperSnapshot<P extends object, A extends 'inline' | 'stacked'> = Readonly<P & UiStepperProps &
  (A extends 'stacked' ? { stepGroupStyle?: UiInlineStyle } : { stepGroupStyle?: never }) & UiSemanticOptions<UiStepperSlot>>;
export type UiStepperDefinition<P extends object, A extends 'inline' | 'stacked'> = {
  motions?: UiButtonDefinition<'action', Record<never, never>>['motions'];
  /** One normalized decorative root. Slots and content are forwarded from the stepper scope. */
  presentValue(props: UiStepperSnapshot<P, A>, scope: UiSemanticScope<UiStepperSlot>): UiNode;
  presentStep: UiButtonDefinition<'action', { direction: UiStepperDirection; stepper: UiStepperSnapshot<P, A> }>['present'];
};
export declare const stepper: Readonly<{
  /** Fixed arrangement and explicit host-owned step availability. No editable draft or repeat behavior. */
  define<P extends object = Record<never, never>>(id: string, definition: UiStepperDefinition<P, 'inline'> &
    { arrangement?: 'inline' }): UiSemanticComponent<UiStepperProps & P & { stepGroupStyle?: never }, UiStepperSlot>;
  define<P extends object = Record<never, never>>(id: string, definition: UiStepperDefinition<P, 'stacked'> &
    { arrangement: 'stacked' }): UiSemanticComponent<UiStepperProps & P & { stepGroupStyle?: UiInlineStyle }, UiStepperSlot>;
}>;

/** The host owns the draft text (including empty or temporarily invalid text). */
export type UiNumberFieldProps = UiStepperProps & UiTextControlProps<number | null>;
type UiNumberFieldSnapshot<P extends object, A extends 'inline' | 'stacked'> =
  UiStepperSnapshot<P & UiNumberFieldProps, A>;
export type UiNumberFieldDefinition<P extends object, A extends 'inline' | 'stacked'> = {
  motions?: UiStepperDefinition<P, A>['motions'];
  focusMotions?: UiButtonDefinition<'action', Record<never, never>>['motions'];
  /** Decorative content of the independent focus-request button. */
  presentValue(props: UiNumberFieldSnapshot<P, A>, scope: UiSemanticScope<UiStepperSlot>): UiButtonPresentation;
  presentStep: UiButtonDefinition<'action', { direction: UiStepperDirection; stepper: UiNumberFieldSnapshot<P, A> }>['present'];
};
export type UiNumericEditorKind = 'i32' | 'i64' | 'f32' | 'f64';
/** Apply/preview text is the complete token from the editor, not an input fragment. */
export type UiNumericEditorDecision = Readonly<{ type: 'apply'; text: string }> |
  Readonly<{ type: 'preview'; text: string | null }> | Readonly<{ type: 'begin' | 'commit' | 'cancel' }>;
export declare const numberField: Readonly<{
  /** Mounted numeric edit callback. Invalid Apply emits no command; invalid or null Preview
   * clears the admitted native draft. i64 remains exact. The editor supplies complete text and
   * semantic decisions; focus, caret/IME, model normalization and commit admission remain native.
   * This callback does not change the binary64 presentation contract of define(). */
  focused<K extends UiNumericEditorKind>(props: UiSettingCallbackProps<NoInfer<UiSettingWireScalarMap[K]>>,
    kind: K, decide: (current: UiSettingFocusedInputProps<NoInfer<UiSettingWireScalarMap[K]>>) =>
      UiNumericEditorDecision | null): UiSettingFocusedCommand<UiSettingScalarApply<K>, UiSettingScalarPreview<K>> | null;
  /** Controlled presentation; text editing and IME remain host-owned. */
  define<P extends object = Record<never, never>>(id: string, definition: UiNumberFieldDefinition<P, 'inline'> &
    { arrangement?: 'inline' }): UiSemanticComponent<UiNumberFieldProps & P & { stepGroupStyle?: never }, UiStepperSlot>;
  define<P extends object = Record<never, never>>(id: string, definition: UiNumberFieldDefinition<P, 'stacked'> &
    { arrangement: 'stacked' }): UiSemanticComponent<UiNumberFieldProps & P & { stepGroupStyle?: UiInlineStyle }, UiStepperSlot>;
}>;
