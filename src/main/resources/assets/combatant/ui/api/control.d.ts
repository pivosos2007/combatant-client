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

/** Determines which controlled state fields and native motion signals a button accepts. */
export type UiButtonKind = 'action' | 'icon' | 'toggle' | 'checkbox' | 'radio';
type UiSelectableButtonKind = 'toggle' | 'checkbox' | 'radio';
/** Named decorative content regions; all input belongs to the button root. */
export type UiButtonSlot = 'leading' | 'label' | 'trailing';
/** Native interaction signals and the controlled boolean fields admitted for this kind. */
export type UiButtonSignal<K extends UiButtonKind> = UiInteractionSignal | 'disabled' | (K extends UiSelectableButtonKind ? 'selected' : never) | (K extends 'checkbox' ? 'indeterminate' : never);
/** Host-supplied action references. Optional pointer actions have no fallback to the primary action. */
export type UiButtonActions = {
  /** Registered native action reference, including while disabled. */
  onClick: UiActionRef;
  onSecondaryClick?: UiActionRef;
  onAuxiliaryClick?: UiActionRef;
};
/** Invocation state. Selectable buttons require selected; only checkboxes accept mixed state. */
export type UiButtonProps<K extends UiButtonKind> = UiButtonActions & {
  /** Blocks native activation when true; defaults to false. The action reference remains required. */
  disabled?: boolean;
  /** Selects zero-duration motions for native interaction and declared controlled signals. */
  reducedMotion?: boolean;
} & (K extends UiSelectableButtonKind ? { selected: boolean } : { selected?: never })
  & (K extends 'checkbox' ? { indeterminate?: boolean } : { indeterminate?: never });
/** Visual contribution returned synchronously; actions and state remain on the component root. */
export type UiButtonPresentation = {
  style?: UiInlineStyle;
  class?: string;
  /** Decorative content only. Native activation is owned by the root button. */
  children?: UiChildInput;
};
/** Cold kit declaration; each invocation composes one native activation root. */
export type UiButtonDefinition<K extends UiButtonKind, P extends object> = {
  /** Custom prop defaults only; identity, slots, modifiers, actions and controlled state are reserved. */
  defaults?: Partial<P> & { [K in keyof UiButtonActions]?: never };
  /** Native motion profile compiled once for the signals admitted by this button kind. */
  motions?: Readonly<Partial<Record<UiButtonSignal<K>, UiMotionDeclaration>>>;
  /**
   * Receives shallow-frozen invocation props and scope. The modifier sequence is an immutable
   * copy, applied in order after this callback returns. Nested custom objects and child nodes
   * are not deep-frozen; treat them as read-only inputs. Return decorative children only.
   * @param props Current controlled state and custom presentation props.
   * @param scope Normalized semantic key, children and named slots for this invocation.
   * @returns Style, class and/or decoration of the single activation root.
   */
  present(props: Readonly<P & UiButtonProps<K> & UiSemanticOptions<UiButtonSlot>>,
    scope: UiSemanticScope<UiButtonSlot>): UiButtonPresentation;
};
export declare const control: Readonly<{
  /**
   * Makes a normalized decorative subtree passive while preserving root identity.
   * @returns The original node when already passive, otherwise a normalized copy.
   * @throws TypeError for active controls/actions, unsupported nodes, cycles or guard violations.
   * @throws RangeError for excessive nested decoration.
   */
  decoration(node: UiNode): UiNode;
  /**
   * Creates a reusable semantic button factory with a single native activation root.
   * The shared modifier pipeline rejects replacement of action references, controlled state and
   * motion profile, or active decoration, including through nested semantic roots. Style changes
   * and already-passive decoration are allowed. The factory does not register native handlers.
   * @param id Semantic component identity; combined with each invocation's local key.
   * @param kind State and motion contract for the button.
   * @param definition Custom defaults, motions and synchronous presentation callback.
   * @returns Factory for normalized guarded button nodes.
   * @throws TypeError for invalid definitions or invalid invocation props and modifier results.
   */
  defineButton<K extends UiButtonKind, P extends object = Record<never, never>>(
    id: string, kind: K, definition: UiButtonDefinition<K, P>
  ): UiSemanticComponent<P & UiButtonProps<K>, UiButtonSlot>;
}>;

/** @internal Flat triples of child reference, key and type captured before modifiers run. */
export type UiOwnedChildren = readonly (UiNode | string)[];
/** @internal Captures direct owned child references, keys and types; pass the result unchanged to validation. */
export declare function captureOwnedChildren(children: readonly UiNode[]): UiOwnedChildren;
/** @internal Rejects active shell fields, changed owned children or modified identities after a custom modifier. */
export declare function validateOwnedShell(node: UiNode, expected: UiOwnedChildren): void;
/** @internal Rechecks an owned activation root using its registered component guard. */
export declare function revalidateOwnedComponent(node: UiNode): void;
/** @internal Requires a normalized passive decoration without changing it. */
export declare function validateOwnedDecoration(node: UiNode): void;
/** @internal Attaches button validation and a frozen controlled state record to a raw-key native button. */
export declare function guardOwnedButton(node: UiNode): UiNode;
