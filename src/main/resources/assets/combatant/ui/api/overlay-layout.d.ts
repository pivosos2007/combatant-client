/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiModifier, UiNode } from './ui.js';

/** Explicit absolute stack shell. Insets are nonnegative logical UI units from
 * the root's inner box. Vertical fill is authored on the child, not an alignment. */
export type UiOverlayLayer<Name extends string = string> = Readonly<{
  name: Name;
  horizontal?: 'start' | 'center' | 'end' | 'stretch';
  vertical?: 'start' | 'center' | 'end';
  insets?: Readonly<Partial<Record<'left' | 'top' | 'right' | 'bottom', number>>>;
}>;
export type UiOverlayDeclaration = 'content' | UiOverlayLayer;
type LayerName<L extends readonly UiOverlayDeclaration[]> = Extract<L[number], UiOverlayLayer>['name'];
/** All declared names must be supplied. Only a non-primary layer accepts null;
 * its shell is retained but its child is absent. Nodes require stable keys. */
export type UiOverlayItems<N extends string> = Readonly<{ content: UiNode } & Record<Exclude<N, 'content'>, UiNode | null>>;
/** The root is a native stack; normal frame, paint, spacing and clipping styles
 * are admitted. No class can override its structural layout. */
export type UiOverlayStyle = Omit<UiInlineStyle, 'display' | 'flexDirection' | 'gridTemplateColumns' | 'gridTemplateRows' | 'overflow'> & {
  display?: never; flexDirection?: never; gridTemplateColumns?: never; gridTemplateRows?: never;
  overflow?: 'visible' | 'hidden';
};
export type UiOverlayComponent<N extends string> = (props: {
  key: string; items: UiOverlayItems<N>; style?: UiOverlayStyle; modifiers?: readonly UiModifier[];
  class?: never; children?: never; slots?: never;
}) => UiNode;
export declare const overlayLayout: Readonly<{
  /** Cold declaration of 1..32 ordered entries, exactly one 'content' and unique
   * named layers. Native absolute placement and stack alignment determine actual
   * geometry. Primary content participates in flow; layers do not contribute to
   * normal-flow intrinsic measurement. No z-index, projection, transform,
   * framebuffer isolation or hit-test policy is granted by this declaration. */
  define<const L extends readonly UiOverlayDeclaration[]>(id: string, declarations: L): UiOverlayComponent<LayerName<L>>;
}>;
