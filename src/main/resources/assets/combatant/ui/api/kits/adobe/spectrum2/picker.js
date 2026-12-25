/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
// Native owner still admits the rectangular portal and routes the existing raw anchor key.
import { ui } from '../../../ui.js';
import { select } from '../../../select.js';
import { anchorSnapshot, pickerText, anchorButton } from './select-anchor-presentation.js';
import { SpectrumFoundation } from './foundation.js';
export class SpectrumPicker extends AbstractActionComponent {
  static opening(width,height,options) { return select.opening(width,height,options); }
  static render(props={}) {
    const key=ui.str(props.key,'s2:picker'),palette=SpectrumFoundation.colors(props.colors);
    const width=Math.max(130,ui.num(props.width,360));
    const selected=props.selected===undefined?(ui.str(props.value,'')||null):props.selected;
    const snapshot=anchorSnapshot(props,selected,props.onClick);
    const {text,hasValue}=pickerText(props.items,selected,props.selectedText,props.placeholder||'Select…');
    const disabled=snapshot.blocked,opened=snapshot.open,inline=!!props.labelHidden,top=inline?0:30,fieldH=inline?40:44;
    return anchorButton({key,width,height:top+fieldH,snapshot,children:[
        ...(!inline?[SpectrumFoundation.text(`${key}:label`,props.label||'Choose option',0,0,width,24,{size:16,strong:true})]:[]),
        SpectrumFoundation.rect(`${key}:field`,0,top,width,fieldH,8,disabled?palette.disabledSurface:palette.field,
          disabled?palette.disabled:opened?palette.accent:palette.border,opened&&!disabled?2:1),
        SpectrumFoundation.rect(`${key}:hover`,0,top,width,fieldH,8,'#00000000',undefined,0,{
          stateSource:'parent',fillReactive:{base:palette.text,alphaBase:0,alphaTerms:disabled?{}:{hover:.06,press:.10}}}),
        SpectrumFoundation.text(`${key}:selected`,text,14,top,width-54,fieldH,
          {size:17,color:disabled?palette.disabled:hasValue?palette.text:palette.muted}),
        ui.svg({key:`${key}:chevron`,asset:'chevron-down',tint:disabled?palette.disabled:palette.text,interactive:false,
          style:ui.absolute(width-35,top+(fieldH-18)/2,18,18)})
      ]});
  }
}
