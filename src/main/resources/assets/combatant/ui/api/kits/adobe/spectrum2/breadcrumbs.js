/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractNavigationComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { actionGroup } from '../../../action-group.js';
import { navigationRoute } from '../../../navigation-route.js';
import { SpectrumFoundation } from './foundation.js';
import { navigationButton, navigationShell } from './navigation-presentation.js';

// Compatibility with the Java lab's hidden-index calculation. This is a
// preferred-width estimate only, not text measurement or native layout.
const preferred=(item,size)=>Math.max(42,Math.ceil(String(item.label||'').length*size*.54)+22);

export class SpectrumBreadcrumbs extends AbstractNavigationComponent {
  static layout(items,width,size=16,forceCollapse=false) {
    const projection=navigationRoute.path(items,{width,measure:item=>preferred(item,size),forceCollapse});
    // Retain the documented caller-facing shape; the common projection itself
    // uses tagged overflow, never a fake collection item ID.
    return {visible:projection.visible.map(cell=>cell.kind==='overflow'?{item:{id:'__overflow',label:'…'},i:-1}:
      {item:cell.entry.item,i:cell.index}),hidden:projection.hidden.map(cell=>cell.entry.item)};
  }
  static render(props={}) {
    const key=ui.str(props.key,'s2:breadcrumbs'),p=SpectrumFoundation.colors(props.colors);
    const items=props.items===undefined?[]:props.items;
    const width=Math.max(160,ui.num(props.width,520)),height=ui.str(props.size,'M')==='L'?44:36;
    const size=height===44?19:16;
    const disabled=!!props.disabled,readOnly=!!props.readOnly;
    const [overflow]=actionGroup.project([{id:'overflow',onClick:props.onOverflow}],{disabled,readOnly});
    const projection=navigationRoute.path(items,{width,measure:item=>preferred(item,size),
      forceCollapse:props.collapse===true,allowCollapse:props.onOverflow!==undefined,disabled,readOnly});
    // The host uses this exact raw overflow key. Reject the reserved identity,
    // including in the hidden partition, instead of aliasing two action roots.
    for(const cell of [...projection.visible,...projection.hidden])if(cell.kind==='route'&&
        (typeof cell.entry.key!=='string'||cell.entry.key==='overflow')){
      throw new TypeError('Spectrum breadcrumb IDs must be stable strings other than overflow.');
    }
    const children=[],headers=[],decorations=[];
    const decorate=node=>{const passive=control.decoration(node);children.push(passive);decorations.push(passive);};
    for(const [index,cell] of projection.visible.entries()){
      const isOverflow=cell.kind==='overflow',entry=isOverflow?overflow:cell.entry;
      const w=cell.width,nodeKey=`${key}:${entry.key}`,label=isOverflow?'…':entry.item.label||'';
      if(index>0){
        const sep=projection.separatorWidth,icon=Math.min(16,sep);
        decorate(ui.stack({key:`${key}#separator:${entry.key}`,style:{width:sep,height,flexShrink:0},
          interactive:false,children:[ui.svg({key:`${nodeKey}:separator`,asset:'chevron-right',tint:p.muted,
            interactive:false,style:ui.absolute(0,(height-icon)/2,icon,icon)})]}));
      }
      const pad=Math.min(8,w/4),labelWidth=w-2*pad;
      if(!isOverflow&&cell.current){
        decorate(ui.stack({key:nodeKey,style:{width:w,height,flexShrink:0,clip:true,overflow:'hidden'},
          interactive:false,children:[SpectrumFoundation.text(`${nodeKey}:current`,label,pad,0,labelWidth,height,
            {size,strong:true,color:disabled?p.disabled:p.text})]}));
        continue;
      }
      const inset=Math.min(1,w/4);
      const button=navigationButton({key:nodeKey,entry,reducedMotion:props.reducedMotion??false,
        style:{width:w,height,flexShrink:0,clip:true,overflow:'hidden'},children:[
          SpectrumFoundation.rect(`${nodeKey}:hover`,0,1,w,height-2,5,'#00000000',undefined,0,
            {stateSource:'parent',fillReactive:{base:p.text,alphaBase:0,alphaTerms:entry.blocked?{}:{hover:.065,press:.11}}}),
          SpectrumFoundation.rect(`${nodeKey}:focus`,inset,1,w-2*inset,height-2,5,'#00000000',p.focus,2,
            {stateSource:'parent',strokeReactive:{base:p.focus,alphaBase:0,alphaTerms:entry.blocked?{}:{focusVisible:1}}}),
          SpectrumFoundation.text(`${nodeKey}:label`,label,pad,0,labelWidth,height,
            {size,color:entry.blocked?p.disabled:p.muted})]});
      children.push(button);headers.push(button);
    }
    const row=ui.row({key:`${key}:path`,style:{width:'fill',height,gap:0,alignItems:'center'},
      interactive:false,pointerEvents:'none',children});
    const root=ui.stack({key,style:{width,height},interactive:false,pointerEvents:'none',children:[row]});
    return navigationShell(root,headers,decorations,[row]);
  }
}
