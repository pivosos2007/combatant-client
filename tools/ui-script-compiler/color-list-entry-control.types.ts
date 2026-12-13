/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { settingControl, type UiCatalogColorListEntryPresentation } from '../../src/main/resources/assets/combatant/ui/api/setting-control.js';
import { colorControl } from '../../src/main/resources/assets/combatant/ui/api/color-control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import type { UiCompositeCatalogState } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
const Color = colorControl.define<{entryId: string; inherited: boolean; rainbow: boolean; editing: boolean}>('Entry', {
  present: props => ({children:ui.text(props.inherited ? 'inherit' : props.entryId)}),
});
const Channel = settingControl.defineColorListEntryChannel('minecraft:stone','alpha',1,{},(_p,_scope,c)=>{
  const controlled: UiCatalogColorListEntryPresentation<'alpha'> = c;
  const channel: 'alpha' = c.channel;
  void controlled; void channel;
  return Color({key:'channel',...c});
});
declare const list: UiCompositeCatalogState<'color-list'>;
declare const gradient: UiCompositeCatalogState<'gradient'>;
Channel({key:'entryColor',state:list,hueHint:0});
Channel({key:'entryColor',state:null,hueHint:120});
// @ts-expect-error a gradient binding is not a color-list binding
Channel({key:'entryColor',state:gradient,hueHint:0});
// @ts-expect-error hue hint is host supplied
Channel({key:'entryColor',state:list});
// @ts-expect-error native entry ID is fixed at declaration
settingControl.defineColorListEntryChannel('minecraft:stone','alpha',1,{entryId:'other'},()=>ui.button({}));
// @ts-expect-error inherited is native projected state
settingControl.defineColorListEntryChannel('minecraft:stone','alpha',1,{inherited:true},()=>ui.button({}));
// @ts-expect-error unsupported color channel
settingControl.defineColorListEntryChannel('minecraft:stone','rgb',1,{},()=>ui.button({}));
