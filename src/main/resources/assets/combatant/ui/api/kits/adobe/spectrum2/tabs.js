/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractNavigationComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
// native host no longer patches the raw :indicator and :tab keys.
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { actionGroup } from '../../../action-group.js';
import { text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';
import { navigationButton, navigationShell } from './navigation-presentation.js';

export class SpectrumTabs extends AbstractNavigationComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:tabs'),p=SpectrumFoundation.colors(props.colors);
    const w=Math.max(1,ui.num(props.width,480));
    const entries=actionGroup.project(props.items===undefined?[]:props.items,{
      selectionMode:'single',selectedKeys:props.selected==null?[]:[props.selected],
      disabled:!!props.disabled,readOnly:!!props.readOnly});
    const itemW=w/Math.max(1,entries.length), selectedIndex=entries.findIndex(entry=>entry.selected);
    const pad=Math.min(8,itemW/4);
    const headers=entries.map(entry=>{
      if(typeof entry.key!=='string')throw new TypeError('Spectrum tab IDs must be stable strings.');
      const tabKey=`${key}:tab:${entry.key}`,disabled=entry.blocked;
      return navigationButton({key:tabKey,entry,reducedMotion:props.reducedMotion??false,
        style:{width:itemW,height:48,flexShrink:0,display:'flex',flexDirection:'row',
          alignItems:'center',justifyContent:'center',paddingLeft:pad,paddingRight:pad,
          clip:true,overflow:'hidden'},children:[
          SpectrumFoundation.rect(`${tabKey}:hover`,0,0,itemW,45,6,'#00000000',undefined,0,{
            stateSource:'parent',fillReactive:{base:p.text,alphaBase:0,alphaTerms:disabled?{}:{hover:.06,press:.1}}}),
          baseText(`${tabKey}:label`,ui.str(entry.item.label,entry.key),{
            size:16,strong:true,align:'center',color:disabled?p.disabled:p.muted,
            reactive:{base:disabled?p.disabled:p.muted,mix:disabled?p.disabled:p.text,mixTerms:{selected:1}},
            style:{flexGrow:1,minWidth:0,textAlign:'center',whiteSpace:'nowrap',textOverflow:'ellipsis',maxLines:1},
          }),
        ]});
    });
    const strip=ui.row({key:`${key}:strip`,style:{width:'fill',height:48},interactive:false,pointerEvents:'none',children:headers});
    const decorations=[SpectrumFoundation.rect(`${key}:divider`,0,46,w,1,0,p.border),
      SpectrumFoundation.rect(`${key}:indicator`,selectedIndex<0?0:selectedIndex*itemW+pad,45,
        selectedIndex<0?0:itemW-2*pad,3,1,selectedIndex<0?'#00000000':p.accent)].map(control.decoration);
    const root=ui.stack({key,style:{width:w,height:48},interactive:false,pointerEvents:'none',children:[strip,...decorations]});
    return navigationShell(root,headers,decorations,[strip]);
  }
}
