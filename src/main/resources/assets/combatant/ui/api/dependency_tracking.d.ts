/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiRenderContext } from './ui.js';

/** Recorded dependency entry as a [kind, path] pair. */
export type UiRenderDependency = readonly [kind: string, path: readonly string[]];
/** Unwrapped render tree and observed dependency paths; null dependencies denote overflow. */
export type UiRenderTrackedResult<R> = Readonly<{
  tree: R;
  dependencies: readonly UiRenderDependency[] | null;
}>;
/** Internal dependency-tracking render helper used by tests and authoring diagnostics.
 * Runs one synchronous render over a transient tracked projection and unwraps escaped
 * subtrees before returning; asynchronous render results throw. */
export declare function renderTracked<P extends object, R>(
  render: (context: UiRenderContext<P>) => R, context: UiRenderContext<P>
): UiRenderTrackedResult<R>;
