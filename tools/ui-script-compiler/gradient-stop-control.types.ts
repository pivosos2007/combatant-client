/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settingControl, type UiCatalogGradientStopPosition } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
import { slider } from '../../src/main/resources/assets/combatant/ui/api/slider.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiCompositeCatalogState } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
const Position = slider.define<{stopId: string; argb: number; rainbow: boolean}>('Position', {
  present: props => ({children:ui.text(props.stopId)}),
});
const Stop = settingControl.defineGradientStopPosition('middle',1,{},(_p,_scope,c)=>{
  const controlled: UiCatalogGradientStopPosition = c;
  const min: 0 = c.min;
  const max: 1 = c.max;
  void controlled; void min; void max;
  return Position({key:'position',...c});
});
declare const gradient: UiCompositeCatalogState<'gradient'>;
declare const color: UiCompositeCatalogState<'color'>;
Stop({key:'gradient',state:gradient});
Stop({key:'gradient',state:null});
// @ts-expect-error position editor requires a gradient state
Stop({key:'gradient',state:color});
// @ts-expect-error target is fixed at declaration, not a kit default
settingControl.defineGradientStopPosition('middle',1,{stopId:'other'},()=>ui.button({}));
// @ts-expect-error bounds belong to the normalized native gradient domain
settingControl.defineGradientStopPosition('middle',1,{max:100},()=>ui.button({}));
// @ts-expect-error native activation is not a kit default
settingControl.defineGradientStopPosition('middle',1,{onClick:'fake'},()=>ui.button({}));
