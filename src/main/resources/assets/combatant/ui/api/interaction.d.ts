/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiModifier } from './ui.js';

/** Native input-produced state channels, not writable authored target values. */
export type UiInteractionSignal = 'hover' | 'press' | 'focus' | 'focusVisible';
/** Easing names supported by retained native interaction-state transitions. */
export type UiMotionEasing = 'linear' | 'smoothstep' | 'ease-in-cubic' | 'ease-out-cubic' |
  'ease-in-out-cubic' | 'ease-in-back' | 'ease-out-back';
/** Integral milliseconds in [0, 2^24], or the same duration with an explicit easing.
 * Omitted easing selects ease-out-cubic. Zero duration is instantaneous. */
export type UiMotionDeclaration = number | { durationMs: number; easing?: UiMotionEasing };
/** Canonical immutable retained transition value. Neither field is a playback command. */
export type UiResolvedInteractionMotion = Readonly<{ durationMs: number; easing: UiMotionEasing }>;
/** @internal Shared admission for theme tokens and retained interaction declarations.
 * Returns a frozen duration/easing pair; rejects nonintegral/invalid durations, unsupported easing and non-data fields. */
export declare function normalizeInteractionMotion(value: UiMotionDeclaration, key: string): UiResolvedInteractionMotion;
/** Controlled target values, not interpolated values; disabled is boolean and native input names are reserved. */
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
/** Source declaration for the node's own retained state, not a subscription or input handler. */
export type UiInteractionSource = {
  /** Snapshot of custom target values; numbers in [0,1]. Native input signals are reserved. */
  values?: UiInteractionValues;
  /** Integral milliseconds in [0,2^24]; omitted signals retain native defaults. */
  motions?: Readonly<Record<string, UiMotionDeclaration>>;
  /** Makes the four native signals and all declared custom signals instantaneous.
   * If values already exist on the node, every existing custom signal must also be covered. */
  reducedMotion?: boolean;
};
/** Timing overrides without new target values. Reduced motion also covers the four native input channels. */
export type UiMotionProfile = {
  motions?: Readonly<Record<string, UiMotionDeclaration>>;
  /** Custom signal names requiring zero duration even when no normal override exists. */
  signals?: readonly string[];
};
/** Selects a precompiled modifier; false/omitted selects normal policy, true selects instantaneous policy. */
export type UiMotionSelector = (reducedMotion?: boolean) => UiModifier;
/** Retained resolved-color reaction evaluated against the selected native state source. */
export type UiReactiveColor = {
  /** Resolved #RRGGBB or alpha-first #AARRGGBB. */
  base: `#${string}`;
  /** Second resolved color; required when mixBase or mixTerms is supplied. */
  mix?: `#${string}`;
  /** Constant mix fraction in [0,1]. */
  mixBase?: number;
  /** Additive coefficients in [-1,1]. */
  mixTerms?: Readonly<Record<string, number>>;
  /** Constant alpha factor in [0,1]. */
  alphaBase?: number;
  /** Additive coefficients in [-1,1]. Native evaluation clamps the final alpha. */
  alphaTerms?: Readonly<Record<string, number>>;
};
/** One or more color targets driven by a single source. Fill/stroke and text/glow require separate native node types. */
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
  /** Compiles a reusable self-state modifier. Existing declarations must be absent or the
   * same compiled maps; conflicting source/disabled state or reduced-motion coverage throws
   * TypeError at application. No target state or input is mutated during authoring. */
  source(definition: UiInteractionSource): UiModifier;
  /** Compiles both motion policies once. Apply the selected modifier after controlled values,
   * to the original source node. Existing conflicting motion maps and uncovered custom signals
   * in reduced mode throw TypeError. The selector does not start a clock or subscribe to state. */
  motionProfile(definition: UiMotionProfile): UiMotionSelector;
  /** Compiles retained color reactions. Invalid targets, conflicting existing source/reactions
   * and parent-source nodes declaring local state are rejected. Reapplication of the same
   * declaration is a no-op; native rendering evaluates the actual interpolated colors. */
  visual(definition: UiInteractionVisual): UiModifier;
}>;
