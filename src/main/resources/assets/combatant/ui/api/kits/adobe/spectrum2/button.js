/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Spectrum 2-inspired implementation; not Adobe source code. */
// TODO: Implement Spectrum button presentation over UiButton, retaining variants, outline, size, disabled and interaction visuals; delegate activation and focus to shared behavior.
import { SpectrumFoundation } from './foundation.js';
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';

// Both the legacy entry point and semantic button share exactly the same skin.
const BUTTON_SIZES={XS:32,S:32,M:40,L:48,XL:56,small:32,medium:40,large:48,extraLarge:56};
const EMPTY_PROPS=Object.freeze({});
const BUTTON_STATES=[Object.freeze({disabled:false}),Object.freeze({disabled:true})];
const RENDER_STATE_MOTIONS=Object.freeze({
  hover:Object.freeze({durationMs:130,easing:'out-cubic'}),
  press:Object.freeze({durationMs:90,easing:'out-cubic'}),
});
function buttonPresentation(props) {
    const key=ui.str(props.key,'s2:button');
    const p=SpectrumFoundation.colors(props.colors);
    const variant=ui.str(props.variant,'primary');
    const outline=!!props.outline && (variant==='primary'||variant==='secondary'||variant==='negative');
    const requestedSize=ui.str(props.size,'M');
    const height=BUTTON_SIZES[requestedSize]||40;
    const width=Math.max(80,ui.num(props.width,132));
    const radius=height/2, disabled=!!props.disabled;
    const bg=outline?'#00000000':variant==='accent'?p.accent:
      variant==='negative'?p.danger:variant==='secondary'?p.raised:p.text;
    const fg=outline?(variant==='negative'?p.danger:p.text):
      (variant==='accent'||variant==='negative')?p.onAccent:p.background;
    const fill=disabled?(outline?'#00000000':p.disabledSurface):bg;
    const textColor=disabled?p.disabled:fg;
    const stateColor=(variant==='accent'||variant==='negative')?'#FFFFFFFF':
      outline?p.text:'#FF000000';
    const children=[
      SpectrumFoundation.rect(`${key}:container`,0,0,width,height,radius,fill,
        outline?(disabled?p.disabled:variant==='negative'?p.danger:variant==='secondary'?p.border:p.text):undefined,outline?1.5:0),
      SpectrumFoundation.rect(`${key}:state`,0,0,width,height,radius,'#00000000',undefined,0,{
        stateSource:'parent',fillReactive:{base:stateColor,alphaBase:0,
          alphaTerms:disabled?{}:{hover:.10,press:.17}}}),
      SpectrumFoundation.text(`${key}:label`,props.label||'Button',12,0,width-24,height,{strong:true,
        align:'center',size:16,color:textColor})
    ];
    return { key, width, height, cursor: SpectrumFoundation.cursor(disabled), disabled, children };
}

/** Shared action root for new compositions; input and motion ownership are in control. */
export const SpectrumSemanticButton = control.defineButton('spectrum2:button', 'action', {
  motions: { hover: { durationMs: 130, easing: 'ease-out-cubic' },
    press: { durationMs: 90, easing: 'ease-out-cubic' } },
  present(props) {
    const view = buttonPresentation(props);
    return { class: view.cursor, style: { width: view.width, height: view.height, flexShrink: 0 },
      children: view.children };
  },
});

export class SpectrumButton {
  static render(props=EMPTY_PROPS) {
    const { key, width, height, cursor, disabled, children } = buttonPresentation(props);
    const nodeProps={key,class:ui.abs(0,0,width,height,cursor),
      stateValues:BUTTON_STATES[disabled?1:0],stateMotions:RENDER_STATE_MOTIONS};
    if(!disabled) nodeProps.onClick=props.onClick;
    nodeProps.children=children;
    return ui.button(nodeProps);
  }
}
