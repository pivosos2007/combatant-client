/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle } from './ui.js';

export type UiSlotLayers<S extends string> = Readonly<Partial<Record<S, UiInlineStyle>>>;
export type UiSlotVariants<S extends string> = Readonly<Record<string, Readonly<Record<string, UiSlotLayers<S>>>>>;
export type UiSlotSelection<V> = Readonly<{ [A in keyof V]?: Extract<keyof V[A], string> }>;
export type UiSlotRecipeDefinition<S extends string, V extends UiSlotVariants<S>> = Readonly<{
  /** 1–32 unique regions. Names identify authored styles, not native nodes. */
  slots: readonly S[];
  base?: UiSlotLayers<NoInfer<S>>;
  /** At most 32 axes and 256 options in total. */
  variants?: V;
  defaults?: UiSlotSelection<NoInfer<V>>;
  compound?: readonly { when: UiSlotSelection<NoInfer<V>>; slots: UiSlotLayers<NoInfer<S>> }[];
}>;
export type UiSlotRecipe<S extends string, V extends UiSlotVariants<S>> = (
  selection?: UiSlotSelection<V>,
  layers?: { theme?: UiSlotLayers<S>; override?: UiSlotLayers<S> }
) => Readonly<Record<S, UiInlineStyle>>;

export declare const styleSlots: Readonly<{
  /** Compiles through ui.styleRecipe once per region. Resolve with the same selection
   * for every region: base, theme, selected variants, compounds, override.
   * Returns fresh style records; apply them to existing nodes or component slots.
   * Recompile when the authored theme scope changes. No state or layout subscription. */
  define<const S extends string, const V extends UiSlotVariants<NoInfer<S>> = {}>(
    definition: UiSlotRecipeDefinition<S, V>
  ): UiSlotRecipe<S, V>;
}>;
