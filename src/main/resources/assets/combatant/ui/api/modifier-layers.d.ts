/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier, UiNode } from './ui.js';

/** One explicitly requested native panel boundary, not a framebuffer layer.
 * Static style is applied before the ordered modifiers on this panel. */
export type UiModifierLayer = Readonly<{
  name: string;
  style?: UiInlineStyle;
  modifiers?: readonly UiModifier[];
}>;

/** Exactly one keyed content root. Named overrides apply after that layer's
 * static modifiers; outer modifiers apply last to the outermost panel only. */
export type UiModifierLayersProps<Name extends string> = Readonly<{
  key: string;
  children: UiNode;
  class?: string;
  styles?: Partial<Record<Name, UiInlineStyle>>;
  modifiers?: readonly UiModifier[];
  slots?: never;
}>;

export declare const modifierLayers: Readonly<{
  /**
   * Compile 1..16 fixed named panel boundaries in outer-to-inner order, with up
   * to 128 declared modifiers total. Names are unique stable identifiers. Each
   * panel is passive and has one guarded child; its default flow is column/stretch.
   * Use ui.modify for same-box style merges rather than introducing a boundary.
   * Native layout and rendering remain authoritative; this does not establish
   * isolation, a stacking context, a new input owner or measured layout.
   * Content keys/types and the definition must stay compatible to retain identity.
   * @throws TypeError or RangeError for invalid declarations or invocations.
   */
  define<const L extends readonly UiModifierLayer[]>(id: string, layers: L):
    (props: UiModifierLayersProps<L[number]['name']>) => UiNode;
}>;
