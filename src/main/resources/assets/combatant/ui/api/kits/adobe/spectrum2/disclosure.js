/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractNavigationComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { navigation } from '../../../navigation.js';
import { SpectrumFoundation } from './foundation.js';
import { expansionHeader, flatQuad, navigationShell } from './navigation-presentation.js';

export class SpectrumDisclosure extends AbstractNavigationComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:disclosure'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(170,ui.num(props.width,450));
    const size=ui.str(props.size,'M').toUpperCase(),sizes={S:[15,40],M:[17,48],L:[19,56],XL:[21,64]};
    const [titleSize,rowH]=Object.hasOwn(sizes,size)?sizes[size]:sizes.M;
    const quiet=!!props.quiet,panelH=Math.max(42,ui.num(props.panelHeight,86));
    const [entry]=navigation.projectExpansion([{id:key,expanded:props.expanded,onClick:props.onClick}],
      {mode:'single',disabled:!!props.disabled,readOnly:!!props.readOnly});
    const children=[],decorations=[],shells=[];
    const decorate=node=>{const passive=control.decoration(node);children.push(passive);decorations.push(passive);};
    if(!quiet)decorate(flatQuad(`${key}:divider`,0,0,width,1,p.border));
    const header=expansionHeader({key:`${key}:trigger`,decorationKey:key,entry,title:props.title||'Details',
      titleSize,width,height:rowH,palette:p,reducedMotion:props.reducedMotion??false});
    children.push(header);
    if(props.presentContent!==undefined&&typeof props.presentContent!=='function'){
      throw new TypeError('Disclosure presentContent must be a JS presentation callback.');
    }
    if(entry.open){
      // Called only for the committed open snapshot; the header's disabled or
      // read-only state never disables independent content controls.
      const content=props.presentContent===undefined?control.decoration(SpectrumFoundation.text(`${key}:content`,
        ui.str(props.content,''),14,11,width-28,panelH-14,{size:16,color:p.muted,wrap:true,maxLines:4})):
        props.presentContent(Object.freeze({width,height:panelH}));
      const panel=ui.stack({key:`${key}:panel`,style:ui.absolute(0,rowH,width,panelH,{clip:true,overflow:'hidden'}),
        interactive:false,pointerEvents:'none',children:content});
      shells.push(panel);children.push(panel);
    }
    if(!quiet)decorate(flatQuad(`${key}:end`,0,rowH+(entry.open?panelH:0),width,1,p.border));
    const root=ui.stack({key,style:{width,height:rowH+(entry.open?panelH:0)+(quiet?0:1)},
      interactive:false,pointerEvents:'none',children});
    return navigationShell(root,[header],decorations,shells);
  }
}
