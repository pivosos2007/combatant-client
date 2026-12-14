/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { numberField } from '../../src/main/resources/assets/combatant/ui/api/stepper.js';
import type { UiSettingCallbackProps, UiSettingFocusedCommand, UiSettingScalarApply,
  UiSettingScalarPreview } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';

declare const floatInput: UiSettingCallbackProps<number>;
declare const longInput: UiSettingCallbackProps<number | bigint>;
declare const boolInput: UiSettingCallbackProps<boolean>;
const scalar: UiSettingFocusedCommand<UiSettingScalarApply<'f32'>, UiSettingScalarPreview<'f32'>> | null =
  numberField.focused(floatInput, 'f32', current => current.editing ? {type: 'preview', text: '.25'} : {type: 'begin'});
const exact: UiSettingFocusedCommand<UiSettingScalarApply<'i64'>, UiSettingScalarPreview<'i64'>> | null =
  numberField.focused(longInput, 'i64', current => ({type: 'apply', text: String(current.committed)}));
numberField.focused(floatInput, 'f64', () => ({type: 'preview', text: null}));
numberField.focused(floatInput, 'i32', () => null);
// @ts-expect-error a binary64 callback cannot consume a possibly bigint snapshot
numberField.focused(longInput, 'f64', () => ({type: 'cancel'}));
// @ts-expect-error boolean is not a numeric editor kind
numberField.focused(boolInput, 'boolean', () => null);
// @ts-expect-error an editor decision supplies text, not an arbitrary wire number
numberField.focused(floatInput, 'f32', () => ({type: 'preview', text: 5}));
// @ts-expect-error only Preview can explicitly clear a token
numberField.focused(floatInput, 'f32', () => ({type: 'apply', text: null}));
void scalar; void exact;
