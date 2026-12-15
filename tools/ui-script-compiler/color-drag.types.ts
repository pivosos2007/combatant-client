/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { colorControl } from '../../src/main/resources/assets/combatant/ui/api/color-control.js';
import type { UiColorSettingSnapshot, UiGradientSettingSnapshot, UiSettingCallbackProps,
  UiSettingCompositePreview, UiSettingDragCommand } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';

declare const color: UiSettingCallbackProps<UiColorSettingSnapshot>;
declare const gradient: UiSettingCallbackProps<UiGradientSettingSnapshot>;
const drag: UiSettingDragCommand<UiSettingCompositePreview<'color'>> | null = colorControl.drag(color, 'alpha', 0, 'y', true);
const stop: UiSettingDragCommand<UiSettingCompositePreview<'gradient'>> | null = colorControl.dragStop(gradient, 'middle', 'area', 0);
const position: UiSettingDragCommand<UiSettingCompositePreview<'gradient'>> | null = colorControl.dragStopPosition(gradient, 'middle');
void [drag, stop, position];
// @ts-expect-error SV area has a fixed orientation.
colorControl.drag(color, 'area', 0, 'y');
// @ts-expect-error Gradient and color callback types are distinct.
colorControl.drag(gradient, 'hue', 0);
// @ts-expect-error A gradient target requires a stable stop ID.
colorControl.dragStop(gradient, 2, 'hue', 0);
// @ts-expect-error Color is not a gradient snapshot.
colorControl.dragStopPosition(color, 'middle');
// @ts-expect-error A position owner is not a color channel.
colorControl.dragStop(gradient, 'middle', 'position', 0);
