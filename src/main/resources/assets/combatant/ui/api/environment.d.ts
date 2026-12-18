/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiThemeScope } from './theme.js';

declare const keyIdentity: unique symbol;
declare const bindingIdentity: unique symbol;
declare const scopeIdentity: unique symbol;
/** Identity-keyed, invariant in the decoded value. Names are diagnostic only. */
export type UiEnvironmentKey<T> = Readonly<{ [keyIdentity]: (value: T) => T }>;
/** Opaque validated replacement or explicit reset. Does not grant native authority. */
export type UiEnvironmentBinding = Readonly<{ [bindingIdentity]: true }>;
/** Immutable, explicit lexical scope. No implicit current scope or global stack. */
export type UiEnvironmentScope = Readonly<{ [scopeIdentity]: true }>;
export type UiSafeArea = Readonly<{ left: number; top: number; right: number; bottom: number }>;
export type UiEnvironmentControlPolicy = Readonly<{ disabled: boolean; readOnly: boolean; reducedMotion: boolean }>;
export declare const environment: Readonly<{
  /** Existing immutable theme scope; density and typography stay in that scope. Locale and
   * safe area default to unavailable. Direction defaults to ltr; contentScale defaults to 1.
   * Flags are monotonic within a subtree. Values alone do not enable native RTL, scaling or input. */
  keys: Readonly<{
    theme: UiEnvironmentKey<UiThemeScope | undefined>;
    locale: UiEnvironmentKey<string | undefined>;
    direction: UiEnvironmentKey<'ltr' | 'rtl'>;
    contentScale: UiEnvironmentKey<number>;
    safeArea: UiEnvironmentKey<UiSafeArea | undefined>;
    disabled: UiEnvironmentKey<boolean>;
    readOnly: UiEnvironmentKey<boolean>;
    reducedMotion: UiEnvironmentKey<boolean>;
  }>;
  root: UiEnvironmentScope;
  /** Custom decoder validates and returns immutable data. Runs only for fallback and bindings.
   * Keep the key declaration stable; equal diagnostic names do not share identity. */
  key<T>(name: string, fallback: NoInfer<T>, decode: (value: unknown) => T): UiEnvironmentKey<T>;
  /** Explicit value, including undefined only for keys that admit it. */
  bind<T>(key: UiEnvironmentKey<T>, value: NoInfer<T>): UiEnvironmentBinding;
  /** Restore the declared default; ancestor true flags cannot be reset. */
  reset<T>(key: UiEnvironmentKey<T>): UiEnvironmentBinding;
  /** Up to 128 distinct bindings per derivation, 256 nondefault effective keys. */
  derive(parent: UiEnvironmentScope, ...bindings: UiEnvironmentBinding[]): UiEnvironmentScope;
  read<T>(scope: UiEnvironmentScope, key: UiEnvironmentKey<T>): T;
  /** Pass a derived scope to lexical composition; no implicit node, subscription or context stack. */
  provide<R>(parent: UiEnvironmentScope, bindings: readonly UiEnvironmentBinding[],
    compose: (scope: UiEnvironmentScope) => R): R;
  /** Explicit projection for compatible semantic controls. Not a native admission check. */
  control(scope: UiEnvironmentScope, local?: Partial<UiEnvironmentControlPolicy>): UiEnvironmentControlPolicy;
}>;
