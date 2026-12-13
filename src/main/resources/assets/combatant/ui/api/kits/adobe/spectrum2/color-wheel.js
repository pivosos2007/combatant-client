/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
// TODO: Style UiColorWheel using shared color state and input mapping; retain existing wheel assets and appearance.
import { SpectrumFoundation } from './foundation.js';
import { color } from '../../../paint.js';
import { hsvHex,colorHandle } from './color-utils.js';
export class SpectrumColorWheel {
  static render(props={}){
    const key=ui.str(props.key,'s2:color-wheel'),p=SpectrumFoundation.colors(props.colors);
    const size=Math.max(144,ui.num(props.size,224)),disabled=!!props.disabled;
    const hue=color.wrapHue(ui.num(props.hue,265));
    const r=size*.416,theta=hue*Math.PI/180-Math.PI/2;
    const x=size/2+r*Math.cos(theta),y=size/2+r*Math.sin(theta);
    const children=[ui.image({key:`${key}:hue-map`,assetType:'texture',
      asset:'combatant:textures/ui/spectrum2/hue_wheel.png',tint:'#FFFFFFFF',
      interactive:false,style:ui.absolute(0,0,size,size)}),
      ...colorHandle(key,x,y,hsvHex(hue,100,100),p)];
    if(disabled)children.push(ui.shape({key:`${key}:disabled`,shape:'circle',
      style:ui.absolute(0,0,size,size),fill:'#88303030',interactive:false}));
    return ui.button({key,class:ui.abs(0,0,size,size,SpectrumFoundation.cursor(disabled)),
      stateValues:{disabled},...(disabled?{}:{onClick:props.onChange||'lab:adobe:color:noop'}),children});
  }
}
