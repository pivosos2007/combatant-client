/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiActionRef, UiChildInput, UiInlineStyle, UiNode, UiSemanticComponent, UiSemanticOptions, UiSemanticScope } from './ui.js';
import type { UiInteractionSignal, UiMotionDeclaration } from './interaction.js';

/** Controlled display value and host-owned input policy. Nullability belongs to the family. */
export type UiValueControlProps<T> = {
  value: T;
  disabled?: boolean;
  readOnly?: boolean;
  reducedMotion?: boolean;
};

export type UiButtonKind = 'action' | 'icon' | 'toggle' | 'checkbox' | 'radio';
type UiSelectableButtonKind = 'toggle' | 'checkbox' | 'radio';
export type UiButtonSlot = 'leading' | 'label' | 'trailing';
export type UiButtonSignal<K extends UiButtonKind> = UiInteractionSignal | 'disabled' | (K extends UiSelectableButtonKind ? 'selected' : never) | (K extends 'checkbox' ? 'indeterminate' : never);
/** Host-supplied action references. Optional pointer actions have no fallback to the primary action. */
export type UiButtonActions = {
  /** Registered native action reference, including while disabled. */
  onClick: UiActionRef;
  onSecondaryClick?: UiActionRef;
  onAuxiliaryClick?: UiActionRef;
};
export type UiButtonProps<K extends UiButtonKind> = UiButtonActions & {
  disabled?: boolean;
  reducedMotion?: boolean;
} & (K extends UiSelectableButtonKind ? { selected: boolean } : { selected?: never })
  & (K extends 'checkbox' ? { indeterminate?: boolean } : { indeterminate?: never });
export type UiButtonPresentation = {
  style?: UiInlineStyle;
  class?: string;
  /** Decorative content only. Native activation is owned by the root button. */
  children?: UiChildInput;
};
export type UiButtonDefinition<K extends UiButtonKind, P extends object> = {
  defaults?: Partial<P> & { [K in keyof UiButtonActions]?: never };
  motions?: Readonly<Partial<Record<UiButtonSignal<K>, UiMotionDeclaration>>>;
  present(props: Readonly<P & UiButtonProps<K> & UiSemanticOptions<UiButtonSlot>>,
    scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
};
export declare const control: Readonly<{
  /** Makes a normalized decorative subtree passive; rejects interactive controls and actions. */
  decoration(node: UiNode): UiNode;
  /**
   * The root owns the authored actions, controlled state and motion profile. The shared modifier
   * pipeline rejects replacements of these fields and active decoration, including through nested
   * semantic roots. Style changes and already-passive decoration are allowed.
   */
  defineButton<K extends UiButtonKind, P extends object = Record<never, never>>(
    id: string, kind: K, definition: UiButtonDefinition<K, P>
  ): UiSemanticComponent<P & UiButtonProps<K>, UiButtonSlot>;
}>;
