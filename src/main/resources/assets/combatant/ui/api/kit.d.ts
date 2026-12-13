/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiThemeScope } from './theme.js';
import type { UiInlineStyle, UiSemanticComponent } from './ui.js';
import type { UiButtonKind, UiButtonDefinition, UiButtonProps, UiButtonSlot } from './control.js';
import type { UiChoiceMode, UiChoiceItem, UiChoiceDefinition, UiChoiceProps } from './choice.js';
import type { UiStepperDefinition, UiStepperProps, UiStepperSlot } from './stepper.js';
import type { UiDisclosureDefinition, UiDisclosureProps, UiTabsDefinition, UiTabsProps } from './navigation.js';
import type { UiPanelRegion, UiRowRegion, UiPanelSlot, UiRowSlot, UiPresentationDefinition, UiPresentationProps } from './presentation.js';

type ButtonRoles = { action: 'actionButton'; icon: 'iconButton'; toggle: 'toggleButton'; checkbox: 'checkbox'; radio: 'radio' };
type ChoiceRoles = { single: 'singleChoice'; multiple: 'multipleChoice' };
type PanelRole = 'panel' | 'section' | 'card';
type RowRole = 'settingRow' | 'detailRow';
export type UiKitRole = ButtonRoles[UiButtonKind] | ChoiceRoles[UiChoiceMode] | 'numberStepper' | 'disclosure' | 'tabs' | PanelRole | RowRole;
declare const roleBrand: unique symbol;
type Role<R extends UiKitRole, P extends object, S extends string> = UiSemanticComponent<P, S> & { readonly [roleBrand]: R };
/** Role provenance is checked by the compiler; the brand has no wire representation. */
export type UiKitRoles = { readonly [R in UiKitRole]: { readonly [roleBrand]: R } };
export interface UiKitBuilder {
  button<K extends UiButtonKind, P extends object = Record<never, never>>(kind: K, definition: UiButtonDefinition<K, P>):
    Role<ButtonRoles[K], P & UiButtonProps<K>, UiButtonSlot>;
  choice<M extends UiChoiceMode, T extends UiChoiceItem = UiChoiceItem>(mode: M, definition: UiChoiceDefinition<T>):
    Role<ChoiceRoles[M], UiChoiceProps<M, T>, never>;
  numberStepper<P extends object = Record<never, never>>(definition: UiStepperDefinition<P, 'inline'> & { arrangement?: 'inline' }):
    Role<'numberStepper', P & UiStepperProps & { stepGroupStyle?: never }, UiStepperSlot>;
  numberStepper<P extends object = Record<never, never>>(definition: UiStepperDefinition<P, 'stacked'> & { arrangement: 'stacked' }):
    Role<'numberStepper', P & UiStepperProps & { stepGroupStyle?: UiInlineStyle }, UiStepperSlot>;
  disclosure<P extends object = Record<never, never>>(definition: UiDisclosureDefinition<P>): Role<'disclosure', P & UiDisclosureProps, never>;
  tabs<T extends UiChoiceItem = UiChoiceItem>(definition: UiTabsDefinition<T>): Role<'tabs', UiTabsProps<T>, never>;
  panel<R extends PanelRole>(role: R, definition?: UiPresentationDefinition<UiPanelRegion>): Role<R, UiPresentationProps<UiPanelRegion>, UiPanelSlot>;
  row<R extends RowRole>(role: R, definition?: UiPresentationDefinition<UiRowRegion>): Role<R, UiPresentationProps<UiRowRegion>, UiRowSlot>;
}
export declare const kit: Readonly<{
  /** All supported roles must be built and returned. Scope changes recompile presentation, not role identity. */
  define<C extends UiKitRoles>(id: string, author: (scope: UiThemeScope, builder: UiKitBuilder) => C & Record<Exclude<keyof C, UiKitRole>, never>):
    (scope: UiThemeScope) => Readonly<C>;
}>;
