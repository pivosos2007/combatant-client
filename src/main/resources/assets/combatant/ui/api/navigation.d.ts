/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiActionGroupEntry, UiActionGroupItem } from './action-group.js';
import type { UiButtonActions, UiButtonDefinition, UiButtonPresentation, UiButtonSlot } from './control.js';
import type { UiChoiceDefinition, UiChoiceItem, UiChoiceProps } from './choice.js';
import type { UiActionRef, UiInlineStyle, UiNode, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';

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
/** Accordion headers require native action references even while blocked. */
export type UiAccordionItem = UiExpansionItem & UiButtonActions;
type UiNavigationPolicy = UiLazyContent & {
  disabled?: boolean;
  readOnly?: boolean;
  reducedMotion?: boolean;
  class?: string;
  style?: UiInlineStyle;
};
export type UiAccordionProps<T extends UiAccordionItem> = UiNavigationPolicy & { items: readonly T[] };
export type UiAccordionDefinition<T extends UiAccordionItem> = {
  mode?: 'single' | 'multiple';
  motions?: UiButtonDefinition<'toggle', Record<never, never>>['motions'];
  presentHeader(entry: UiExpansionEntry<T>, scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
  /** Called only when expanded; an open panel owns its own input contract. */
  presentContent(entry: UiExpansionEntry<T>): UiNode;
};
type UiStripPolicy = UiNavigationPolicy & { direction?: 'row' | 'column' };
export type UiTrailEntry<T extends UiActionGroupItem> = UiActionGroupEntry<T> & Readonly<{ kind: 'item' }>;
export type UiBreadcrumbsProps<T extends UiActionGroupItem> = UiStripPolicy & { items: readonly T[] };
export type UiStepsProps<T extends UiActionGroupItem> = UiBreadcrumbsProps<T> & { current: T['id'] | null };
export type UiPageItem = UiActionGroupItem & Readonly<{ id: number }>;
type UiPageEdge<K extends 'previous' | 'next'> = Readonly<{ id: K; onClick?: UiActionRef }>;
export type UiPaginationEntry<T extends UiPageItem> =
  | (UiActionGroupEntry<T> & Readonly<{ kind: 'page' }>)
  | (UiActionGroupEntry<UiPageEdge<'previous'>> & Readonly<{ kind: 'previous' }>)
  | (UiActionGroupEntry<UiPageEdge<'next'>> & Readonly<{ kind: 'next' }>);
export type UiPaginationProps<T extends UiPageItem> = UiStripPolicy & {
  /** Ascending one-based keys in the owner-projected page window; includes current when nonempty. */
  pages: readonly T[];
  current: number | null;
  pageCount: number;
  onPrevious?: UiActionRef;
  onNext?: UiActionRef;
};
export type UiNavigationStripDefinition<E> = {
  motions?: UiButtonDefinition<'toggle', Record<never, never>>['motions'];
  /** Decorative content only; selected/blocked and action eligibility come from the entry. */
  present(entry: E): UiButtonPresentation;
};
export declare const navigation: Readonly<{
  /** Detached projection for retained presentations; no timer, state store or content lifecycle. */
  projectExpansion<T extends UiExpansionItem>(items: readonly T[], options?: UiExpansionOptions): readonly UiExpansionEntry<T>[];
  /** Controlled key-stable disclosures; single mode rejects multiple open entries. */
  defineAccordion<T extends UiAccordionItem = UiAccordionItem>(
    id: string, definition: UiAccordionDefinition<T>
  ): UiSemanticComponent<UiAccordionProps<T>, never>;
  /** Complete visible trail; the last destination is current and cannot activate.
   * For owner-projected overflow, use the existing navigationRoute contract separately. */
  defineBreadcrumbs<T extends UiActionGroupItem = UiActionGroupItem>(
    id: string, definition: UiNavigationStripDefinition<UiTrailEntry<T>>
  ): UiSemanticComponent<UiBreadcrumbsProps<T>, never>;
  /** Host supplies current and any domain-specific completion/status in the item payload. */
  defineSteps<T extends UiActionGroupItem = UiActionGroupItem>(
    id: string, definition: UiNavigationStripDefinition<UiTrailEntry<T>>
  ): UiSemanticComponent<UiStepsProps<T>, never>;
  /** Host supplies the page window and action references; boundaries block edge actions.
   * No page fetching, navigation history or JS model mutation. */
  definePagination<T extends UiPageItem = UiPageItem>(
    id: string, definition: UiNavigationStripDefinition<UiPaginationEntry<T>>
  ): UiSemanticComponent<UiPaginationProps<T>, never>;
  /** Controlled disclosure. Closed content is removed, not cached or hidden. */
  defineDisclosure<P extends object = Record<never, never>>(
    id: string, definition: UiDisclosureDefinition<P>
  ): UiSemanticComponent<P & UiDisclosureProps, never>;
  /** Controlled tabs. Selection changes replace the keyed panel; tab activation uses native actions. */
  defineTabs<T extends UiChoiceItem = UiChoiceItem, P extends object = Record<never, never>>(
    id: string, definition: UiTabsDefinition<T, P>
  ): UiSemanticComponent<P & UiTabsProps<T>, never>;
}>;
