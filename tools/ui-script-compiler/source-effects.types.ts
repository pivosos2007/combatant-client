/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { surfaceEffects, type UiSourceEffectScope } from '../../src/main/resources/assets/combatant/ui/api/surface-effects.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

const fx = surfaceEffects.source;
const value: UiSourceEffectScope = fx.scope({CONTENT:[fx.invert(), fx.duotone('#000000', 0xffffff)],
  BORDER:[fx.opacity(.5)], DECORATION:[]}, fx.linear(0,0,1,0));
const Card = surfaceEffects.define({}, (_props, scope) => ui.panel({key:scope.key,meta:{policy:value}}));
Card({key:'card'});
// @ts-expect-error framebuffer backdrop is not a source role
fx.scope({BACKDROP:[fx.invert()]});
// @ts-expect-error source inversion is not destination blending
fx.destinationInvert();
// @ts-expect-error raw operation must contain required strength
fx.scope({CONTENT:[{kind:'invert'}]});
// @ts-expect-error policy authority is native, not authored
fx.scope({CONTENT:[fx.invert()]}, {x0:0,y0:0,x1:1,y1:0,from:0,to:1,curve:'LINEAR',space:'TARGET'});
