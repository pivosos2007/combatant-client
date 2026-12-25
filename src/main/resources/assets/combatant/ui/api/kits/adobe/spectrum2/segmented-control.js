/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSelectionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { SpectrumFoundation } from './foundation.js';
import { choices, choiceTracks, choiceGrid } from './selection-group-presentation.js';
export class SpectrumSegmentedControl extends AbstractSelectionComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:segments'),p=SpectrumFoundation.colors(props.colors);
    const sizes={XS:28,S:32,M:40,L:48,XL:56},size=ui.str(props.size,'M');
    const height=Object.hasOwn(sizes,size)?sizes[size]:40;
    const width=Math.max(1,ui.num(props.width,340));
    const vertical=props.orientation==='vertical',disabled=!!props.disabled;
    const track=props.hideTrack!==true;
    // The host supplies selection. Absence and explicit null both mean no selection.
    const entries=choices(props,'single',props.selectedId==null?[]:[props.selectedId]);
    const count=Math.max(1,entries.length);
    const insetX=track?Math.min(4,width/4):0,insetY=track?4:0;
    const innerWidth=width-2*insetX;
    const gapX=vertical?0:Math.min(track?2:8,innerWidth/(2*count));
    const gapY=vertical?2:0;
    const ih=vertical?height:height-2*insetY;
    // For a segmented track the complete supplied collection occupies one axis.
    // Fit the gap before dividing; tiny allocations never create negative cells.
    const minimum=vertical?innerWidth:(innerWidth-gapX*(count-1))/count;
    const frame=choiceTracks(entries.length,innerWidth,ih,minimum,!vertical,gapX,gapY,vertical?1:count);
    const totalHeight=vertical?Math.max(height,frame.height)+2*insetY:height;
    const radius=Math.min(12,height*.26);
    const children=[];
    if(track)children.push(control.decoration(SpectrumFoundation.rect(`${key}:track`,0,0,width,totalHeight,
      radius+3,disabled?p.disabledSurface:p.field,p.border,1)));
    const grid=choiceGrid(key,entries,frame,insetX,insetY,(item,view)=>{
      const {key:nodeKey,width:iw,selected:isSelected,disabled:itemDisabled,onClick}=view;
      const id=item.id;
      const surface=isSelected?(itemDisabled?p.disabledSurface:p.raised):'#00000000';
      const border=isSelected&&!itemDisabled?p.border:'#00000000';
      const labelColor=itemDisabled?p.disabled:isSelected?p.text:p.muted;
      return ui.button({key:nodeKey,
        style:{cursor:SpectrumFoundation.cursor(itemDisabled)},
        stateValues:{selected:isSelected,disabled:itemDisabled},
        stateMotions:{hover:{durationMs:110,easing:'out-cubic'},press:{durationMs:85,easing:'out-cubic'},
          focusVisible:{durationMs:100,easing:'out-cubic'}},
        ...(itemDisabled?{}:{onClick}),children:[
          SpectrumFoundation.rect(`${nodeKey}:bg`,0,0,iw,ih,radius,surface,border,isSelected?1:0),
          SpectrumFoundation.rect(`${nodeKey}:hover`,0,0,iw,ih,radius,'#00000000',undefined,0,{
            stateSource:'parent',fillReactive:{base:p.text,alphaBase:0,
              alphaTerms:itemDisabled?{}:{hover:.06,press:.12}}}),
          SpectrumFoundation.text(`${nodeKey}:label`,ui.str(item.label,id),Math.min(8,iw/4),0,iw-2*Math.min(8,iw/4),ih,
            {align:'center',size:ih<33?14:16,strong:isSelected,color:labelColor}),
          SpectrumFoundation.rect(`${nodeKey}:focus`,-2,-2,iw+4,ih+4,radius+2,
            '#00000000',p.focus,2,{stateSource:'parent',strokeReactive:{base:p.focus,
              alphaBase:0,alphaTerms:itemDisabled?{}:{focusVisible:1}}})
        ]});
    });
    if(grid!==undefined)children.push(grid);
    return ui.stack({key,style:{width,height:totalHeight},interactive:false,pointerEvents:'none',children});
  }
}
