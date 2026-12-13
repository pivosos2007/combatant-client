/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiActionGroupEntry, UiActionGroupItem } from './action-group.js';
import type { UiButtonActions, UiButtonDefinition } from './control.js';
import type { UiChoiceDefinition, UiChoiceItem, UiChoiceProps } from './choice.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticComponent, UiSemanticOptions } from './ui.js';

type UiLazyContent = { children?: never; slots?: never };
export type UiDisclosureProps = UiLazyContent & Omit<UiButtonActions, 'onClick'> & {
  open: boolean;
  onToggle: UiActionRef;
  /** Disables the header only; content retains its own input contract. */
  disabled?: boolean;
  /** Blocks the header activation without disabling open content. */
  readOnly?: boolean;
  reducedMotion?: boolean;
  class?: string;
  style?: UiInlineStyle;
};
type UiDisclosureSnapshot<P extends object> = Readonly<P & UiDisclosureProps & UiSemanticOptions<never>>;
export type UiDisclosureDefinition<P extends object> = {
  motions?: UiButtonDefinition<'toggle', Record<never, never>>['motions'];
  presentHeader: UiButtonDefinition<'toggle', { disclosure: UiDisclosureSnapshot<P> }>['present'];
  /** Invoked only for an open disclosure. May return a subtree with native controls. */
  presentContent(snapshot: UiDisclosureSnapshot<P>): UiNode;
};
/** Disabled/readOnly apply only to the strip; the panel owns its own input contract. */
export type UiTabsProps<T extends UiChoiceItem> = Omit<UiChoiceProps<'single', T>, 'direction'> & UiLazyContent & {
  stripStyle?: UiInlineStyle;
};
export type UiTabsDefinition<T extends UiChoiceItem, P extends object = Record<never, never>> = {
  arrangement?: 'top' | 'leading';
  motions?: UiChoiceDefinition<T>['motions'];
  presentTab: UiChoiceDefinition<T>['present'];
  /** Invoked only for the selected visible item. Missing or null selection mounts no panel. */
  presentPanel(item: Readonly<T>, snapshot: Readonly<P & UiTabsProps<T> & UiSemanticOptions<never>>): UiNode;
};
/** Retained expansion projection. A sampled transition is never an input admission. */
export type UiExpansionItem = UiActionGroupItem & Readonly<{ expanded?: boolean; progress?: number }>;
export type UiExpansionEntry<T extends UiExpansionItem> = UiActionGroupEntry<T> & Readonly<{
  open: boolean; progress: number;
}>;
export type UiExpansionOptions = Readonly<{ mode?: 'single' | 'multiple'; disabled?: boolean; readOnly?: boolean }>;
export declare const navigation: Readonly<{
  /** Detached projection for retained presentations; no timer, state store or content lifecycle. */
  projectExpansion<T extends UiExpansionItem>(items: readonly T[], options?: UiExpansionOptions): readonly UiExpansionEntry<T>[];
  /** Controlled disclosure. Closed content is removed, not cached or hidden. */
  defineDisclosure<P extends object = Record<never, never>>(
    id: string, definition: UiDisclosureDefinition<P>
  ): UiSemanticComponent<P & UiDisclosureProps, never>;
  /** Controlled tabs. Selection changes replace the keyed panel; tab activation uses native actions. */
  defineTabs<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(
    id: string, definition: UiTabsDefinition<T, P>
  ): UiSemanticComponent<P & UiTabsProps<T>, never>;
}>;
