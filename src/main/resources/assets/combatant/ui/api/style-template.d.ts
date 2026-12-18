/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle } from './ui.js';
import type { UiEnvironmentBinding, UiEnvironmentScope } from './environment.js';
import type { UiSlotLayers, UiSlotVariants, UiSlotSelection, UiSlotRecipeDefinition, UiSlotRecipe } from './style-slots.js';

/** A complete visual replacement of the fixed template schema. Every declared variant option
 * must be present, possibly as an empty map. Slot names cannot be added or replaced.
 * Omitted base/default/compound layers are empty, not inherited from the old recipe. */
export type UiStyleTemplateReplacement<S extends string, V extends UiSlotVariants<S>> =
  Readonly<Omit<UiSlotRecipeDefinition<S, V>, 'slots' | 'variants'> & { slots?: never } &
    (keyof V extends never ? { variants?: Readonly<Record<string, never>> }
      : { variants: { readonly [A in keyof V]: { readonly [O in keyof V[A]]: UiSlotLayers<S> } } })>;

/** Immutable effective recipe. Existing styleSlots precedence and ordered modifiers are retained. */
export type UiScopedSlotRecipe<S extends string, V extends UiSlotVariants<S>> = {
  (selection?: UiSlotSelection<V>, layers?: { theme?: UiSlotLayers<S>; override?: UiSlotLayers<S> }): Readonly<Record<S, UiInlineStyle>>;
  readonly modifiers: UiSlotRecipe<S, V>['modifiers'];
};

/** Presentation resource handle; it never replaces the component or owns activation. */
export type UiStyleTemplate<S extends string, V extends UiSlotVariants<S>> = Readonly<{
  /** Cold compile of a complete replacement with exactly the fallback's axes/options.
   * Variant precedence stays in the fallback's axis order. Reuse the binding when deriving scopes. */
  bind(replacement: UiStyleTemplateReplacement<S, V>): UiEnvironmentBinding;
  /** Restore the fallback recipe in a derived scope. Omit a binding to inherit instead. */
  reset(): UiEnvironmentBinding;
  /** Constant-time explicit lookup in the existing lexical environment. The result is a stable
   * recipe reference while the effective binding is unchanged; no implicit subscription. */
  forScope(scope: UiEnvironmentScope): UiScopedSlotRecipe<S, V>;
}>;

export declare const styleTemplate: Readonly<{
  /** Declares an immutable style resource. Equal names do not share identity. Only visual
   * style layers are admitted; no behavior, slots' content, native ownership or model writes.
   * Compile at kit/definition time, not on every render. Replacements use environment.derive. */
  define<const S extends string, const V extends UiSlotVariants<NoInfer<S>> = {}>(
    name: string, definition: UiSlotRecipeDefinition<S, V>): UiStyleTemplate<S, V>;
}>;
