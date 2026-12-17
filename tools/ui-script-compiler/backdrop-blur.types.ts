/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { backdropBlur, type UiBackdropBlurOptions } from '../../src/main/resources/assets/combatant/ui/api/backdrop-blur.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const options = { brightness: .8, opacity: .6, mask: { from: 0, to: 1, angle: 90 } } satisfies UiBackdropBlurOptions;
ui.modify(ui.panel(), backdropBlur.modifier(12, options));
ui.modify(ui.row(), backdropBlur.modifier(0));
// @ts-expect-error quality is not an authored visual parameter
backdropBlur.modifier(12,{quality:4});
// @ts-expect-error only the current-target owner route is implemented
backdropBlur.modifier(12,{source:'captured'});
// @ts-expect-error an alpha mask requires both endpoints
backdropBlur.modifier(12,{mask:{from:0}});
// @ts-expect-error logical radius is numeric
backdropBlur.modifier('12px');
