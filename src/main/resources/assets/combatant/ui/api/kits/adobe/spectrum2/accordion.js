/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractNavigationComponent } from '../../common/abstract.js';
/* Retained panels stay mounted at zero height so the host's sampled disclosure
 * animation can patch bounds without a JS clock; the existing key contract is stable. */
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { navigation } from '../../../navigation.js';
import { SpectrumFoundation } from './foundation.js';
import { expansionHeader, flatQuad, navigationShell } from './navigation-presentation.js';

export class SpectrumAccordion extends AbstractNavigationComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:accordion'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(180,ui.num(props.width,420));
    const size=ui.str(props.size,'M').toUpperCase(),density=ui.str(props.density,'regular');
    const sizes={S:[15,40],M:[17,48],L:[19,56],XL:[21,64]};
    const [titleSize,rowBase]=Object.hasOwn(sizes,size)?sizes[size]:sizes.M;
    const rowH=Math.max(32,rowBase+(density==='compact'?-8:density==='spacious'?12:0));
    const quiet=!!props.quiet;
    const rows=navigation.projectExpansion(props.items===undefined?[]:props.items,{
      mode:props.expansionMode??'multiple',disabled:!!props.disabled,readOnly:!!props.readOnly});
    const children=[],headers=[],decorations=[];
    const decorate=node=>{const passive=control.decoration(node);children.push(passive);decorations.push(passive);};
    let y=0;
    for(const entry of rows){
      if(typeof entry.key!=='string')throw new TypeError('Spectrum accordion IDs must be stable strings.');
      const item=entry.item,nodeKey=`${key}:item:${entry.key}`;
      const contentH=Math.max(0,ui.num(item.contentHeight,76)),panelH=contentH*entry.progress;
      if(!quiet)decorate(flatQuad(`${nodeKey}:divider`,0,y,width,1,p.border));
      const header=expansionHeader({key:nodeKey,entry,title:item.title||'',titleSize,width,height:rowH,
        y,palette:p,retained:true,reducedMotion:props.reducedMotion??false});
      headers.push(header);children.push(header);
      // Preserve exact native patch keys, including zero-height retained panels.
      // This subtree is paint-only even while open; interactive lazy content is
      // provided by navigation.defineDisclosure, not this legacy bounds path.
      decorate(ui.stack({key:`${nodeKey}:panel`,style:ui.absolute(0,y+rowH,width,panelH,{clip:true,overflow:'hidden'}),
        interactive:false,children:[SpectrumFoundation.text(`${nodeKey}:content`,item.content||'',16,13,
          width-39,Math.max(1,contentH-16),{size:16,color:SpectrumFoundation.withOpacity(
            entry.blocked?p.disabled:p.muted,Math.min(1,entry.progress*2.25)),wrap:true,maxLines:4})]}));
      y+=rowH+panelH;
    }
    if(!quiet)decorate(flatQuad(`${key}:bottom-divider`,0,y,width,1,p.border));
    const root=ui.stack({key,style:{width,height:y+(quiet?0:1)},interactive:false,pointerEvents:'none',children});
    return navigationShell(root,headers,decorations);
  }
}
