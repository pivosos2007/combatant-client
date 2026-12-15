/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiEvents } from "./ui.js";

export type { UiActionRef } from "./ui.js";

/** Canonical node event names; refs identify actions, not capabilities or callbacks. */
export type UiActionEvent = keyof UiEvents;

/** Same sparse event map accepted by every canonical node factory. */
export type UiActionMap = UiEvents;

/** Detached lexical reference; the native registry resolves the committed origin at dispatch.
 * Template types describe the string shape, not validated hop bounds or an admitted registration. */
export type UiMountedActionRef<N extends string = string> =
  | `@mounted.${N}`
  | `@mounted.${N}:${string}`
  | `@mounted.${number}.${N}`
  | `@mounted.${number}.${N}:${string}`;

/** Optional lexical address and opaque argument. Plain own enumerable data fields only. */
export type UiMountedActionOptions = Readonly<{
  /** Logical component identities outward from the innermost origin, 0–255. Default: 0. */
  hops?: number;
  /** Opaque native argument, validated by the registered handler. No trailing U+0000–U+0020. */
  argument?: string;
}>;

/** Detached action-reference authoring API, independent of registration and dispatch. */
export declare const actions: Readonly<{
  /**
   * Builds a canonical lexical reference usable in any existing node event or control action.
   * The local name has 1–64 ASCII characters: [A-Za-z_][A-Za-z0-9_-]*.
   * The host must register the action on the selected mounted component with the appropriate
   * event type and argument validator. Missing registrations do not fall back to outer owners.
   * Options must contain only own enumerable data fields; accessors are not evaluated.
   * The native registry checks the committed origin, owner lifetime and event/argument policy.
   * Retaining this string does not retain the registration or grant authority to invoke it.
   * @param name - Local ASCII action name.
   * @param options - Logical ancestor hops and opaque argument; undefined uses the defaults.
   * @returns Canonical lexical reference; zero hops and empty arguments are omitted.
   * @throws TypeError for malformed names/options/arguments or trailing U+0000–U+0020.
   * @throws RangeError for nonintegral or out-of-range hops.
   */
  mounted<N extends string>(name: N, options?: UiMountedActionOptions): UiMountedActionRef<N>;
}>;
