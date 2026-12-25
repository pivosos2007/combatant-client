/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';
import { SpectrumFoundation } from './foundation.js';
import { ui } from '../../../ui.js';
import { avatar } from '../../../avatar.js';
import { assets } from '../../../assets.js';
const palette=['#FF426A98','#FF745797','#FF2F7E7E','#FF915F45','#FF596D35','#FF866582'];
export class SpectrumAvatar extends AbstractSurfaceComponent {
  static initials(name) {
    const parts=ui.str(name,'').trim().split(/\s+/).filter(Boolean);
    // Adobe's initials style is limited to Latin names; other scripts use a guest fallback.
    if(parts.length===0||!parts.every(s=>/^[A-Za-z]/.test(s)))return '';
    return (parts[0][0]+(parts.length>1?parts[parts.length-1][0]:'')).toUpperCase();
  }
  static render(props={}) {
    const key=ui.str(props.key,'s2:avatar'),p=SpectrumFoundation.colors(props.colors);
    const size=Math.max(16,Math.min(112,ui.num(props.size,40))),disabled=!!props.disabled;
    const initials=props.guest?'':SpectrumAvatar.initials(props.name||props.initials||'');
    const raw=ui.num(props.tone,0),index=Math.abs(Math.floor(raw))%palette.length;
    const color=disabled?p.disabledSurface:palette[index];
    const stroke=props.showStroke?(props.strokeColor||p.surface):undefined;
    const background=ui.circle({key:`${key}:disc`,style:ui.absolute(0,0,size,size),
      fill:color,stroke,strokeWidth:props.showStroke?2:0,interactive:false});
    const fallback=()=>initials?SpectrumFoundation.text(`${key}:initials`,initials,2,0,size-4,size,
      {size:Math.min(27,Math.max(9,size*.39)),color:disabled?p.disabled:'#FFFFFFFF',
        strong:true,align:'center'}):ui.svg({key:`${key}:guest`,asset:'user',
        tint:disabled?p.disabled:'#FFFFFFFF',style:ui.absolute(size*.23,size*.23,size*.54,size*.54),interactive:false});
    // Use the original request, never reconstruct one from resolved metadata.
    // A centered inscribed square is intentional until circular asset coverage is admitted.
    const content=props.asset==null?fallback():assets.present(props.asset.request,props.asset.metadata,
      (request,metadata)=>{
        if(metadata.kind==='item')throw new TypeError('Avatar does not accept item assets.');
        const extent=size*.65,offset=(size-extent)/2;
        return ui.node(metadata.kind==='svg'?'svg':'image',{...request,key:`${key}:asset`,
          style:{...ui.absolute(offset,offset,extent,extent),opacity:disabled?.5:1},interactive:false});
      },fallback);
    return avatar.surface({key,size,background,content});
  }
}
