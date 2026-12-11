/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiButtonDefinition } from './control.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';

export type UiStepperSlot = 'leading' | 'label' | 'trailing';
export type UiStepperDirection = 'increment' | 'decrement';
export type UiStepperProps = {
  /** Authoritative value; null denotes an unset value. */
  value: number | null;
  canIncrement: boolean;
  canDecrement: boolean;
  onIncrement: UiActionRef;
  onDecrement: UiActionRef;
  disabled?: boolean;
  readOnly?: boolean;
  reducedMotion?: boolean;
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
