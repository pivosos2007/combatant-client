/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settingControl, type UiCatalogGradientStopColorPresentation } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
import { colorControl } from '../../src/main/resources/assets/combatant/ui/api/color-control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiCompositeCatalogState } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
const Color = colorControl.define<{stopId: string; rainbow: boolean; editing: boolean}>('Color', {
  present: props => ({children:ui.text(props.stopId)}),
});
const Channel = settingControl.defineGradientStopColorChannel('middle','alpha',1,{},(_p,_scope,c)=>{
  const controlled: UiCatalogGradientStopColorPresentation<'alpha'> = c;
  const channel: 'alpha' = c.channel;
  void controlled; void channel;
  return Color({key:'channel',...c});
});
declare const gradient: UiCompositeCatalogState<'gradient'>;
declare const color: UiCompositeCatalogState<'color'>;
Channel({key:'gradientColor',state:gradient,hueHint:0});
Channel({key:'gradientColor',state:null,hueHint:120});
// @ts-expect-error a color binding is not a gradient binding
Channel({key:'gradientColor',state:color,hueHint:0});
// @ts-expect-error the host supplies the hue hint
Channel({key:'gradientColor',state:gradient});
// @ts-expect-error unsupported color channel
settingControl.defineGradientStopColorChannel('middle','rgb',1,{},()=>ui.button({}));
// @ts-expect-error target is fixed at declaration
settingControl.defineGradientStopColorChannel('middle','alpha',1,{stopId:'other'},()=>ui.button({}));
// @ts-expect-error the channel is fixed at declaration
settingControl.defineGradientStopColorChannel('middle','alpha',1,{channel:'hue'},()=>ui.button({}));
// @ts-expect-error native capability is not a kit default
settingControl.defineGradientStopColorChannel('middle','alpha',1,{supportsAlpha:true},()=>ui.button({}));
