/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier } from './ui.js';

/** Sparse styles by declared region; omitted regions receive no layer. */
export type UiSlotLayers<S extends string> = Readonly<Partial<Record<S, UiInlineStyle>>>;
/** Ordered axes and named options; each option supplies sparse region layers. */
export type UiSlotVariants<S extends string> = Readonly<Record<string, Readonly<Record<string, UiSlotLayers<S>>>>>;
/** Explicit variant values. Omitted axes use the definition defaults. */
export type UiSlotSelection<V> = Readonly<{ [A in keyof V]?: Extract<keyof V[A], string> }>;
export type UiSlotRecipeDefinition<S extends string, V extends UiSlotVariants<S>> = Readonly<{
  /** 1–32 unique regions in a dense data array. Custom iterators are ignored. Names identify authored styles, not native nodes. */
  slots: readonly S[];
  base?: UiSlotLayers<NoInfer<S>>;
  /** At most 32 axes and 256 options in total. */
  variants?: V;
  defaults?: UiSlotSelection<NoInfer<V>>;
  /** Up to 256 conditions in a dense data array, applied in index order. Every specified option must match. */
  compound?: readonly { when: UiSlotSelection<NoInfer<V>>; slots: UiSlotLayers<NoInfer<S>> }[];
}>;
/** One shared selection over all declared regions. Neither path owns nodes or native state. */
export type UiSlotRecipe<S extends string, V extends UiSlotVariants<S>> = {
  /** Frozen region map containing fresh flattened style records for new nodes. */
  (selection?: UiSlotSelection<V>, layers?: { theme?: UiSlotLayers<S>; override?: UiSlotLayers<S> }): Readonly<Record<S, UiInlineStyle>>;
  /**
   * Returns a frozen map of reusable ordered modifiers for existing nodes.
   * Selection and supplied layers are compiled when this method is called; nested values follow the canonical recipe contract.
   * Each modifier applies base, theme, variants, compounds and override in order;
   * apply it to the original region node, not the result of a previous selection.
   * @throws TypeError for invalid selection, layer or region. The actual node's
   * style constraints and component guards are checked when its modifier is applied.
   */
  modifiers(selection?: UiSlotSelection<V>, layers?: { theme?: UiSlotLayers<S>; override?: UiSlotLayers<S> }): Readonly<Record<S, UiModifier>>;
};

export declare const styleSlots: Readonly<{
  /**
   * Compiles through ui.styleRecipe once per region. Missing region layers are empty;
   * the same selection and precedence apply to all regions. Recompile when definition
   * or captured theme values change. Use modifiers for ordered overlays on existing nodes.
   * @param definition - Region names, base styles and bounded variant declarations.
   * @returns Resolver with fresh style-record and ordered-modifier paths.
   * @throws TypeError for invalid regions, styles or variant conditions.
   * @throws RangeError for invalid region/axis/option/compound counts.
   */
  define<const S extends string, const V extends UiSlotVariants<NoInfer<S>> = {}>(
    definition: UiSlotRecipeDefinition<S, V>
  ): UiSlotRecipe<S, V>;
}>;
