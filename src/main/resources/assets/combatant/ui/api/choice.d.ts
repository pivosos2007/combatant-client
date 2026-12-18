/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiCollectionKey, UiVirtualCollectionProps } from './collection.js';
import type { UiButtonActions, UiButtonDefinition, UiButtonSignal } from './control.js';
import type { UiInlineStyle, UiSemanticComponent, UiNode } from './ui.js';
import type { UiMotionDeclaration } from './interaction.js';
import type { UiVirtualNavigationDeclaration, UiVirtualSelectionView } from './virtual-navigation.js';

export type UiChoiceMode = 'single' | 'multiple';
/** Controlled option. Action references remain required even when activation is blocked. */
export type UiChoiceItem = Readonly<UiButtonActions & {
  id: UiCollectionKey;
  disabled?: boolean;
  /** Item-level host policy; combines with group readOnly without changing selection. */
  readOnly?: boolean;
}>;
export type UiChoiceProps<M extends UiChoiceMode, T extends UiChoiceItem> = {
  items: readonly T[];
  /** Authoritative selection; omitted items may remain selected. */
  selected: M extends 'single' ? T['id'] | null : readonly T['id'][];
  disabled?: boolean;
  /** Group-level host policy: keep selection visible but block option activation. */
  readOnly?: boolean;
  reducedMotion?: boolean;
  direction?: 'row' | 'column';
  style?: UiInlineStyle;
  class?: string;
};
export type UiChoiceDefinition<T extends UiChoiceItem> = {
  motions?: Readonly<Partial<Record<UiButtonSignal<'radio'>, UiMotionDeclaration>>>;
  /** readOnly is the effective group-or-item policy; disabled is the effective native block. */
  present: UiButtonDefinition<'radio', { item: Readonly<T>; readOnly: boolean }>['present'];
};
type UiVirtualChoiceSelection<M extends UiChoiceMode, T extends UiChoiceItem> = M extends 'single'
  ? Readonly<{ selected: T['id'] | null; selectionView?: never } |
      { selected?: never; selectionView: UiVirtualSelectionView | null }>
  : Readonly<{ selected: readonly T['id'][]; selectionView?: never }>;
/** Native window only; selection may include keys outside the window. For single choice,
 * supply either the model's typed key or a detached selection view from the same native
 * viewport. Null view means no published selection. The view is display-only, and the
 * host still owns generation validation, focus, selection writes and activation. */
export type UiVirtualChoiceProps<M extends UiChoiceMode, T extends UiChoiceItem> =
  Omit<UiVirtualCollectionProps<T>, 'context'> & Pick<UiChoiceProps<M, T>, 'disabled' | 'readOnly' | 'reducedMotion'> &
  UiVirtualChoiceSelection<M, T>;
export type UiVirtualChoice<M extends UiChoiceMode, T extends UiChoiceItem> =
  ((props: UiVirtualChoiceProps<M, T>) => UiNode) & Readonly<{
    /** Static host handoff; reading it does not enable keyboard navigation. */
    navigation: UiVirtualNavigationDeclaration & Readonly<{ axis: 'y' }>;
  }>;
export declare const choice: Readonly<{
  /** Each item's action requests a change from the external value owner. No JS selection store. */
  define<M extends UiChoiceMode, T extends UiChoiceItem = UiChoiceItem>(
    id: string, mode: M, definition: UiChoiceDefinition<T>
  ): UiSemanticComponent<UiChoiceProps<M, T>, never>;
  /** id must match the native index definition. Only the projected array is rendered. */
  virtual<M extends UiChoiceMode, T extends UiChoiceItem = UiChoiceItem>(
    id: string, mode: M, definition: UiChoiceDefinition<T>
  ): UiVirtualChoice<M, T>;
}>;
