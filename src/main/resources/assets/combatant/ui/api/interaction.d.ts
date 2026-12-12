/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiModifier } from './ui.js';

export type UiInteractionSignal = 'hover' | 'press' | 'focus' | 'focusVisible';
export type UiMotionEasing = 'linear' | 'smoothstep' | 'ease-in-cubic' | 'ease-out-cubic' |
  'ease-in-out-cubic' | 'ease-in-back' | 'ease-out-back';
export type UiMotionDeclaration = number | { durationMs: number; easing?: UiMotionEasing };
export type UiInteractionValues = Readonly<Record<string, boolean | number>> & {
  disabled?: boolean;
  hover?: never;
  press?: never;
  focus?: never;
  focusVisible?: never;
  hovered?: never;
  pressed?: never;
  focused?: never;
  'focus-visible'?: never;
};
export type UiInteractionSource = {
  /** Snapshot of custom target values; numbers in [0,1]. Native input signals are reserved. */
  values?: UiInteractionValues;
  /** Integral milliseconds in [0,2^24]; omitted signals retain native defaults. */
  motions?: Readonly<Record<string, UiMotionDeclaration>>;
  /** Makes the four native signals and all declared custom signals instantaneous.
   * If values already exist on the node, every existing custom signal must also be covered. */
  reducedMotion?: boolean;
};
export type UiMotionProfile = {
  motions?: Readonly<Record<string, UiMotionDeclaration>>;
  /** Custom signal names requiring zero duration even when no normal override exists. */
  signals?: readonly string[];
};
export type UiMotionSelector = (reducedMotion?: boolean) => UiModifier;
export type UiReactiveColor = {
  /** Resolved #RRGGBB or alpha-first #AARRGGBB. */
  base: `#${string}`;
  mix?: `#${string}`;
  mixBase?: number;
  mixTerms?: Readonly<Record<string, number>>;
  alphaBase?: number;
  /** Additive coefficients in [-1,1]. Native evaluation clamps the final alpha. */
  alphaTerms?: Readonly<Record<string, number>>;
};
export type UiInteractionVisual = {
  /** Parent means the direct native parent; defaults to self. */
  source?: 'self' | 'parent';
  fill?: UiReactiveColor;
  stroke?: UiReactiveColor;
  color?: UiReactiveColor;
  textGlowColor?: UiReactiveColor;
  shadowColor?: UiReactiveColor;
  rippleColor?: UiReactiveColor;
};
export declare const interaction: Readonly<{
  /** Compile a state declaration. Conflicting existing owners are rejected. */
  source(definition: UiInteractionSource): UiModifier;
  /** Compile both motion policies once. Apply after state values; reduced policy rejects uncovered custom signals. */
  motionProfile(definition: UiMotionProfile): UiMotionSelector;
  /** Compile retained color reactions; shape/text targets require corresponding native nodes. */
  visual(definition: UiInteractionVisual): UiModifier;
}>;
