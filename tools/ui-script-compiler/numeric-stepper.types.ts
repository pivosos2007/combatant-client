/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settings, type UiSettingStepperView } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import type { UiStepperProps } from '../../src/main/resources/assets/combatant/ui/api/stepper.js';
import type { UiMountedActionRef } from '../../src/main/resources/assets/combatant/ui/api/actions.js';
const view: UiSettingStepperView<'int'> = { revision: 1n, committed: 2, display: 2, editing: false,
  writable: true, canIncrement: true, canDecrement: false };
const props = settings.stepper('int',view,'inc','dec',2);
const nativeProps: UiStepperProps | null = props;
const increment: UiMountedActionRef<'inc'> | undefined = props?.onIncrement;
// @ts-expect-error long is not a binary64 stepper value
settings.stepper('long',null,'inc','dec');
// @ts-expect-error availability is required
settings.stepper('int',{revision:0,committed:0,display:0,editing:false,writable:true},'inc','dec');
// @ts-expect-error exact action name preserved
const wrong: UiMountedActionRef<'dec'> | undefined = props?.onIncrement;
// @ts-expect-error snapshots are readonly
view.canIncrement = false;
void nativeProps; void increment; void wrong;
