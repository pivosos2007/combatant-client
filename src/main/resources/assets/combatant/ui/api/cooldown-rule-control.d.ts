/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import type { UiNode, UiSemanticOptions } from './ui.js';
import type { UiCatalogSliderPresentation, UiCooldownRule, UiSettingCallbackProps, UiSettingEditCommand } from './setting-control.js';
import type { UiCompositeCatalogState } from './settings.js';

export type UiCooldownNumericField = 'seconds' | 'uses' | 'windowSeconds';
export type UiCooldownDiscreteField = 'enabled' | 'scope' | 'trigger' | 'blockMode';
export type UiCooldownNumericPresentation<F extends UiCooldownNumericField> = UiCatalogSliderPresentation & Readonly<{
  ruleId: string; field: F;
}>;
export type UiCooldownDiscretePresentation<F extends UiCooldownDiscreteField> = Readonly<{
  ruleId: string; field: F; key: string; choice: UiCooldownRule[F];
  selected: boolean; disabled: boolean; readOnly: boolean; onClick: string;
}>;
export type UiCooldownBoundControl = Readonly<{
  render(props: Pick<UiSemanticOptions<string>, 'modifiers'> & {key: string; state: UiCompositeCatalogState<'cooldown-rules'>}): UiNode;
  /** Invoke only for this native catalog declaration, with its fresh settingEdit callback. */
  edit(props: UiSettingCallbackProps<readonly UiCooldownRule[]>): UiSettingEditCommand | null;
}>;
export declare const cooldownRuleControl: Readonly<{
  /** One DRAG owner; native bounds and whole-model atomic admission remain authoritative. */
  defineNumeric<F extends UiCooldownNumericField>(ruleId: string, field: F, hops: number,
    present: (controlled: UiCooldownNumericPresentation<F>) => UiNode): UiCooldownBoundControl;
  /** One CLICK shell; use a checkbox for enabled, radio buttons for enum choices. */
  defineDiscrete<F extends UiCooldownDiscreteField>(ruleId: string, field: F, hops: number,
    present: (controlled: UiCooldownDiscretePresentation<F>) => UiNode): UiCooldownBoundControl;
}>;
