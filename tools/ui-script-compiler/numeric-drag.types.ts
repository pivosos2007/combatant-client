/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { slider } from '../../src/main/resources/assets/combatant/ui/api/slider.js';
import type { UiSettingCallbackProps, UiSettingDragCommand, UiSettingScalarPreview } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';

declare const numeric: UiSettingCallbackProps<number>;
declare const exactLong: UiSettingCallbackProps<number | bigint>;
const result: UiSettingDragCommand<UiSettingScalarPreview<'f32'>> | null =
  slider.drag(numeric, 'f32', {min: 0, max: 1}, 'y', true);
void result;
slider.drag(numeric, 'i32', null);
// @ts-expect-error Exact i64 must not be approximated through pointer geometry.
slider.drag(exactLong, 'i64', {min: 0, max: 1});
// @ts-expect-error The native scalar snapshot must be numeric.
slider.drag(exactLong, 'f64', {min: 0, max: 1});
// @ts-expect-error A range requires both bounds.
slider.drag(numeric, 'f64', {min: 0});
// @ts-expect-error Only native x/y pointer axes are supported.
slider.drag(numeric, 'f64', {min: 0, max: 1}, 'z');
