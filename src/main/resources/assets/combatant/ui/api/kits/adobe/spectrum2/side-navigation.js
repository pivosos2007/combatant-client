/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractNavigationComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { navigationRoute } from '../../../navigation-route.js';
import { SpectrumFoundation } from './foundation.js';
import { navigationButton, navigationShell } from './navigation-presentation.js';

export class SpectrumSideNavigation extends AbstractNavigationComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:side-nav'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(200,ui.num(props.width,320)),h=42;
    const entries=navigationRoute.hierarchy(props.items===undefined?[]:props.items,{
      selected:props.selected??null,disabled:!!props.disabled,readOnly:!!props.readOnly});
    const children=[],headers=[],decorations=[];
    let height=0;
    for(const entry of entries)if(typeof entry.key!=='string')throw new TypeError('Spectrum navigation IDs must be stable strings.');
    for(const entry of entries){
      if(!entry.visible)continue;
      const item=entry.item,indent=Math.min(width-90,entry.depth*21),w=width-indent;
      if(entry.heading){
        const heading=control.decoration(ui.stack({key:`${key}#heading:${entry.key}`,
          style:{width:w,height:h,marginLeft:indent,flexShrink:0},interactive:false,children:[
            SpectrumFoundation.text(`${key}:${entry.key}:header`,item.label||'',12,7,w-24,26,
              {size:14,strong:true,color:p.muted})]}));
        children.push(heading);decorations.push(heading);height+=h;continue;
      }
      const nodeKey=`${key}:item:${entry.key}`,disabled=entry.blocked;
      const node=navigationButton({key:nodeKey,entry,expanded:entry.expandable,reducedMotion:props.reducedMotion??false,
        style:{width:w,height:h,marginLeft:indent,marginBottom:4,flexShrink:0},children:[
          SpectrumFoundation.rect(`${nodeKey}:selection`,1,2,w-2,h-4,6,p.selected,undefined,0,
            {stateSource:'parent',fillReactive:{base:p.selected,alphaBase:0,alphaTerms:{selected:1}}}),
          SpectrumFoundation.rect(`${nodeKey}:hover`,1,2,w-2,h-4,6,'#00000000',undefined,0,
            {stateSource:'parent',fillReactive:{base:p.text,alphaBase:0,alphaTerms:disabled?{}:{hover:.06,press:.1}}}),
          SpectrumFoundation.text(`${nodeKey}:label`,item.label||'',13,0,w-(entry.expandable?47:26),h,
            {size:16,color:disabled?p.disabled:p.text,strong:entry.selected}),
          ...(entry.expandable?[ui.svg({key:`${nodeKey}:chevron`,asset:entry.open?'chevron-down':'chevron-right',
            tint:disabled?p.disabled:p.muted,interactive:false,style:ui.absolute(w-31,13,16,16)})]:[])
        ]});
      children.push(node);headers.push(node);height+=h+4;
    }
    const column=ui.column({key:`${key}:rows`,style:{width:'fill',height:'fill',gap:0,alignItems:'start'},
      interactive:false,pointerEvents:'none',children});
    const root=ui.stack({key,style:{width,height},interactive:false,pointerEvents:'none',children:[column]});
    return navigationShell(root,headers,decorations,[column]);
  }
}
