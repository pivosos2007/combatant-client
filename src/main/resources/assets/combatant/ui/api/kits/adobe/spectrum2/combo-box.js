/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';
/* The raw anchor key is a host input target until the split native editor
 * contract owns focus; the anchor state still projects through the shared select family. */
import { ui } from '../../../ui.js';
import { comboBox } from '../../../select.js';
import { anchorSnapshot, anchorButton } from './select-anchor-presentation.js';
import { SpectrumFoundation } from './foundation.js';
import { fieldTextModel } from '../../common/field.js';
export class SpectrumComboBox extends AbstractFieldComponent {
  static opening(width,height,options) { return comboBox.opening(width,height,options); }
  static render(props={}) {
    const key=ui.str(props.key,'s2:combo'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(205,ui.num(props.width,340));
    const snapshot=anchorSnapshot(props,props.selected===undefined?null:props.selected,props.onOpen);
    const disabled=snapshot.blocked,open=snapshot.open;
    const value=ui.str(props.selectedText,ui.str(props.value,''));
    const field=fieldTextModel({value:open?ui.str(props.query,''):'',
      focused:open&&!disabled,disabled:props.disabled===true,readOnly:props.readOnly===true,
      caretOffset:props.caretOffset,scrollOffset:props.scrollOffset,
      selectionStart:props.selectionStart,selectionEnd:props.selectionEnd});
    const text=open?field.value:'';
    const scroll=open?field.scrollOffset:0;
    const textX=14,textY=28,textWidth=width-61;
    const selection=[];
    if(open&&!disabled&&field.hasSelection){
      const start=Math.max(0,Math.min(textWidth,field.selectionStart-scroll));
      const end=Math.max(0,Math.min(textWidth,field.selectionEnd-scroll));
      if(end>start)selection.push(SpectrumFoundation.rect(`${key}:selection`,textX+start,39,
        end-start,22,2,SpectrumFoundation.withOpacity(p.accent,.33)));
    }
    const caret=open&&!disabled&&!field.hasSelection
      ?[SpectrumFoundation.rect(`${key}:caret`,textX+Math.max(0,Math.min(textWidth-1.5,
        field.caretOffset-scroll)),39,1.5,22,0,p.text)]:[];
    const message=props.invalid?ui.str(props.errorMessage,'Choose a valid option.'):
      ui.str(props.description,'');
    const label=ui.str(props.label,'Combo box')+(props.required?' *':'');
    const children=[
      SpectrumFoundation.text(`${key}:label`,label,0,0,width,24,{size:16,strong:true,
        color:disabled?p.disabled:p.text}),
      SpectrumFoundation.rect(`${key}:surface`,0,28,width,44,7,
        disabled?p.disabledSurface:p.field,props.invalid?p.danger:open?p.accent:p.border,
        props.invalid||open?2:1),
      ...selection,
      SpectrumFoundation.text(`${key}:text`,(open?text:value)||ui.str(props.placeholder,'Select…'),
        textX-scroll,textY,textWidth+scroll,44,
        {size:17,color:disabled?p.disabled:(open?text:value)?p.text:p.muted}),
      ...caret,
      ui.svg({key:`${key}:chevron`,asset:'chevron-down',tint:disabled?p.disabled:p.text,
        interactive:false,style:ui.absolute(width-35,42,18,18)}),
      ...(message?[SpectrumFoundation.text(`${key}:help`,message,0,76,width,26,
        {size:14,color:props.invalid?p.danger:p.muted})]:[])
    ];
    return anchorButton({key,width,height:message?104:76,snapshot,children,textCursor:true});
  }
}
