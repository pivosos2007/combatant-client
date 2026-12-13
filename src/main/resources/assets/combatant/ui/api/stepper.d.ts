/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiButtonDefinition, UiButtonPresentation, UiValueControlProps } from './control.js';
import type { UiTextControlProps } from './text-field.js';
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
export declare const numberField: Readonly<{
  /** Controlled presentation; text editing and IME remain host-owned. */
  define<P extends object = Record<never, never>>(id: string, definition: UiNumberFieldDefinition<P, 'inline'> &
    { arrangement?: 'inline' }): UiSemanticComponent<UiNumberFieldProps & P & { stepGroupStyle?: never }, UiStepperSlot>;
  define<P extends object = Record<never, never>>(id: string, definition: UiNumberFieldDefinition<P, 'stacked'> &
    { arrangement: 'stacked' }): UiSemanticComponent<UiNumberFieldProps & P & { stepGroupStyle?: UiInlineStyle }, UiStepperSlot>;
}>;
