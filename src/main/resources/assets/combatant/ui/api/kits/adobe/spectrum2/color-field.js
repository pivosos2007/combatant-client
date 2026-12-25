/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';
import { SpectrumFoundation } from './foundation.js';
import { fieldFocusAction, fieldTextModel } from '../../common/field.js';
export class SpectrumColorField extends AbstractFieldComponent {
  static render(props={}){
    const key=ui.str(props.key,'s2:color-field'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(152,ui.num(props.width,320));
    const field=fieldTextModel(props);
    const focusAction=fieldFocusAction(props);
    const disabled=field.disabled;
    const focused=field.focused&&!disabled;
    const value=field.value.length>0?field.value:'#7B61FF';
    const valid=/^#[0-9a-fA-F]{6}$/.test(value),invalid=!!props.invalid||!valid;
    const fill=valid?('#FF'+value.slice(1)):p.disabledSurface;
    const children=[
      SpectrumFoundation.text(`${key}:label`,ui.str(props.label,'Hex'),0,0,width,24,
        {size:15,strong:true,color:disabled?p.disabled:p.text}),
      SpectrumFoundation.rect(`${key}:background`,0,29,width,44,6,
        disabled?p.disabledSurface:p.field,invalid?p.danger:focused?p.focus:p.border,focused?2:1),
      SpectrumFoundation.rect(`${key}:swatch`,10,40,22,22,4,fill,p.border,1),
      SpectrumFoundation.text(`${key}:value`,value||'#',42,29,width-54,44,
        {size:17,color:disabled?p.disabled:invalid?p.danger:p.text}),
      ...(focused?[SpectrumFoundation.rect(`${key}:caret`,
        Math.min(width-18,42+Math.max(0,field.caretOffset)),40,1.5,22,0,p.text)]:[]),
      ...(props.description||invalid?[SpectrumFoundation.text(`${key}:help`,
        invalid?ui.str(props.errorMessage,'Enter a 6-digit hex color.'):props.description,
        0,79,width,22,{size:14,color:invalid?p.danger:p.muted})]:[])
    ];
    return ui.button({key,style:ui.absolute(0,0,width,props.description||invalid?104:76,{cursor:SpectrumFoundation.cursor(disabled,field.readOnly?'default':'text')}),
      stateValues:{disabled,focusVisual:focused},interactive:true,disabled,
      ...(disabled||field.readOnly||focusAction===undefined?{}:{onClick:focusAction}),children});
  }
}
