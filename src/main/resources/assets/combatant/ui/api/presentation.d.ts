/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiInlineStyle, UiSemanticComponent } from './ui.js';
import type { UiButtonDefinition, UiButtonKind, UiButtonProps, UiButtonSlot } from './control.js';

export type UiLabelSlot = 'leading' | 'trailing';
export type UiLabelRegion = 'root' | 'leading' | 'content' | 'trailing';
export type UiPanelSlot = 'heading' | 'actions' | 'media' | 'footer';
export type UiRowSlot = 'leading' | 'label' | 'description';
export type UiPanelRegion = 'root' | 'header' | 'heading' | 'actions' | 'media' | 'body' | 'footer';
export type UiRowRegion = 'root' | 'leading' | 'labels' | 'label' | 'description' | 'body';
export type UiRegionStyles<R extends string> = Readonly<Partial<Record<R, UiInlineStyle>>>;
export type UiPresentationDefinition<R extends string> = { styles?: UiRegionStyles<R> };
export type UiPresentationProps<R extends string> = {
  style?: UiInlineStyle;
  class?: string;
  /** Overrides for mounted inner regions. Use style for the root. */
  regionStyles?: UiRegionStyles<Exclude<R, 'root'>>;
};

export type UiActionItemSlot = UiButtonSlot | 'actions';
export type UiActionItemRegion = 'root' | 'actions';
export type UiActionItemDefinition<K extends UiButtonKind, P extends object> = UiPresentationDefinition<UiActionItemRegion> & {
  direction?: 'row' | 'column';
  /** Primary presentation receives custom props and only decorative primary slots/children. */
  button: UiButtonDefinition<K, P> & { defaults?: { style?: never; class?: never; regionStyles?: never } };
};

export declare const presentation: Readonly<{
  /**
   * Passive label, status or value presentation. Children and both slots must be decorative.
   * The root is a native flow panel (row by default); style may select another layout.
   * Region identity and passive input policy are preserved by the shared modifier guard.
   */
  defineLabel(id: string, definition?: UiPresentationDefinition<UiLabelRegion>):
    UiSemanticComponent<UiPresentationProps<UiLabelRegion>, UiLabelSlot>;
  /** Passive panel/section container. Heading and media must be decorative; body/actions/footer may own input. */
  definePanel(id: string, definition?: UiPresentationDefinition<UiPanelRegion>):
    UiSemanticComponent<UiPresentationProps<UiPanelRegion>, UiPanelSlot>;
  /**
   * Primary button and independent action region are siblings. The kit owns nonoverlapping layout.
   * Root style/class/modifiers apply to the passive outer container; disabled affects only the primary button.
   */
  defineActionItem<K extends UiButtonKind, P extends object = Record<never, never>>(
    id: string, kind: K, definition: UiActionItemDefinition<K, P>
  ): UiSemanticComponent<P & UiButtonProps<K> & UiPresentationProps<UiActionItemRegion>, UiActionItemSlot>;
  /** Passive setting/detail row. Leading, label and description must be decorative; children own input. */
  defineRow(id: string, definition?: UiPresentationDefinition<UiRowRegion>):
    UiSemanticComponent<UiPresentationProps<UiRowRegion>, UiRowSlot>;
}>;
