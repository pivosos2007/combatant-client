/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiInt64 } from './ui.js';
import type { UiMountedActionRef } from './actions.js';
import type { UiBooleanGroupState, UiSettingOptionAccess } from './setting-control.js';

export type UiSettingScalarMap = Readonly<{
  boolean: boolean;
  string: string;
  int: number;
  long: UiInt64;
  float: number;
  double: number;
}>;
export type UiSettingScalarKind = keyof UiSettingScalarMap;
/** The native view is null when unavailable; display may be an unnormalized draft while editing. */
export type UiSettingView<K extends UiSettingScalarKind> = Readonly<{
  revision: UiInt64;
  committed: UiSettingScalarMap[K];
  display: UiSettingScalarMap[K];
  editing: boolean;
  writable: boolean;
}>;
export type UiSettingUnavailable = Readonly<{ available: false; writable: false; editing: false }>;
export type UiSettingToggleProps<N extends string = string> = Readonly<{
  selected: boolean;
  disabled: boolean;
  onClick: UiMountedActionRef<N>;
}>;
/** Current shared stepper presents binary64 numbers, not arbitrary i64 values. */
export type UiSettingStepperKind = 'int' | 'float' | 'double';
export type UiSettingStepperView<K extends UiSettingStepperKind> = UiSettingView<K> & Readonly<{
  canIncrement: boolean;
  canDecrement: boolean;
}>;
export type UiSettingStepperProps<I extends string = string, D extends string = string> = Readonly<{
  value: number;
  disabled: boolean;
  readOnly: boolean;
  canIncrement: boolean;
  canDecrement: boolean;
  onIncrement: UiMountedActionRef<I>;
  onDecrement: UiMountedActionRef<D>;
}>;
/** Shared read-side policy projection; not a write capability. */
export declare function optionAccess(state: UiBooleanGroupState | undefined, key: string): UiSettingOptionAccess | 'UNAVAILABLE';
export declare const settings: Readonly<{
  /** Checks the scalar kind and snapshot invariants. Returns the original view, or null. */
  read<K extends UiSettingScalarKind>(kind: K, view: UiSettingView<NoInfer<K>> | UiSettingUnavailable | null): UiSettingView<K> | null;
  catalogToggle(view: UiSettingView<'boolean'> | UiSettingUnavailable | null, action: string):
    Readonly<{selected: boolean; disabled: boolean; onClick: string}> | null;
  groupOption(state: UiBooleanGroupState | undefined, key: string, action: string):
    Readonly<{selected: boolean; disabled: boolean; onClick: string; access: UiSettingOptionAccess}> | null;
  /** Requires a native boolean toggle registration; omit the control when the result is null. */
  toggle<N extends string>(view: UiSettingView<'boolean'> | null, name: N, hops?: number): UiSettingToggleProps<N> | null;
  /** Requires two native step registrations. The native policy determines the proposed value. */
  stepper<K extends UiSettingStepperKind, I extends string, D extends string>(
    kind: K, view: UiSettingStepperView<NoInfer<K>> | null, incrementName: I, decrementName: D, hops?: number
  ): UiSettingStepperProps<I, D> | null;
}>;
