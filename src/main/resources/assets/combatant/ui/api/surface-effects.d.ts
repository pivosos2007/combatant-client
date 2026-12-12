/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiNode, UiSemanticOptions, UiSemanticScope } from './ui.js';

/** Selects an optional owner-authorized effect declaration by stable semantic key.
 * Distinct nested effect scopes must lower to distinct native roots. */
export declare const surfaceEffects: Readonly<{
  define<P extends object, S extends string = string>(defaults: Partial<P>,
    present: (props: Readonly<P & UiSemanticOptions<S> & { key: string }>, scope: UiSemanticScope<S>) => UiNode
  ): (props: P & UiSemanticOptions<S> & { key: string }) => UiNode;
}>;
