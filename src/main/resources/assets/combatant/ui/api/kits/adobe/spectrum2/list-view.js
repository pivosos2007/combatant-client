/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
// TODO: Connect native virtual sources for large lists; this is an eager fixed-row skin.
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { navigationButton } from './navigation-presentation.js';
import { viewEntries, viewColumn, viewSurface } from './collection-view-presentation.js';
import { SpectrumFoundation } from './foundation.js';
export class SpectrumListView {
  static render(props={}) {
    const key=ui.str(props.key,'s2:list-view'),p=SpectrumFoundation.colors(props.colors);
    const w=Math.max(180,ui.num(props.width,420));
    const mode=props.selectionMode??'multiple';
    const entries=viewEntries(props,mode);
    const style=ui.str(props.selectionStyle,'highlight');
    const rowH=props.density==='compact'?47:props.density==='spacious'?75:62;
    const h=12+rowH*entries.length,rw=w-12;
    const children=[],rows=[],actions=[],decorations=[];
    if(!props.quiet){
      const background=control.decoration(SpectrumFoundation.rect(`${key}:background`,0,0,w,h,10,p.surface,p.border,1));
      children.push(background);decorations.push(background);
    }
    entries.forEach((entry,i)=>{
      const {item,key:id,selected:checked}=entry;
      const disabled=entry.blocked;
      const compact=rowH<54,descriptionY=compact?23:31;
      const hasDescription=!!item.description;
      const indicator=style==='checkbox'&&mode!=='none';
      const textX=indicator?47:item.icon?46:15;
      const rowChildren=[
        SpectrumFoundation.rect(`${key}:item:${id}:bg`,0,0,rw,rowH-2,7,
          checked?(style==='highlight'?p.selected:'#00000000'):'#00000000',undefined,0,
          {stateSource:'parent',fillReactive:{base:p.accent,alphaBase:checked&&style==='highlight'?.06:0,
            alphaTerms:disabled?{}:{hover:.08,press:.14}}}),
        SpectrumFoundation.text(`${key}:item:${id}:title`,ui.str(item.label,id),textX,
          hasDescription?(compact?1:7):0,rw-textX-14,hasDescription?(compact?22:26):rowH-3,
          {size:ui.num(props.titleSize,16),strong:checked,color:disabled?p.disabled:p.text,ellipsis:true}),
        ...(!indicator&&item.icon?[ui.svg({key:`${key}:item:${id}:icon`,asset:ui.str(item.icon,'layers'),
          tint:disabled?p.disabled:checked?p.accent:p.muted,interactive:false,
          class:ui.abs(15,Math.max(5,(rowH-23)/2),22,22)})]:[]),
        ...(hasDescription?[SpectrumFoundation.text(`${key}:item:${id}:description`,item.description,
          textX,descriptionY,rw-textX-12,Math.min(23,rowH-2-descriptionY),{size:ui.num(props.descriptionSize,13),color:disabled?p.disabled:p.muted,ellipsis:true})]:[])
      ];
      if(indicator){
        rowChildren.push(SpectrumFoundation.rect(`${key}:item:${id}:check`,14,(rowH-22)/2,18,18,4,
          checked?p.accent:'#00000000',disabled?p.disabled:checked?p.accent:p.border,1.5));
        if(checked)rowChildren.push(ui.svg({key:`${key}:item:${id}:check:mark`,asset:'check',
          tint:p.onAccent,interactive:false,class:ui.abs(15,(rowH-22)/2+1,16,16)}));
      }
      const node=navigationButton({key:`${key}:item:${id}`,entry,
        style:{width:rw,height:rowH-2,clip:true,overflow:'hidden'},
        reducedMotion:props.reducedMotion??false,children:rowChildren});
      actions.push(node);
      const rowChildrenOwned=[node];
      if(i<entries.length-1){
        const separator=control.decoration(SpectrumFoundation.rect(`${key}:separator:${id}`,
          12,rowH-2,rw-24,1,0,p.border));
        rowChildrenOwned.push(separator);decorations.push(separator);
      }
      rows.push(ui.stack({key:`${key}#row:${id}`,style:{width:rw,height:rowH,flexShrink:0},
        interactive:false,pointerEvents:'none',children:rowChildrenOwned}));
    });
    const column=viewColumn({key:`${key}:rows`,x:6,y:6,width:rw,height:h-12,children:rows});
    children.push(column);
    return viewSurface({key,width:w,height:h,children,actions,decorations,shells:[column,...rows]});
  }
}
