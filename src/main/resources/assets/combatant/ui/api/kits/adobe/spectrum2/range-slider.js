/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';
/* Range-endpoint selection presentation; ordering and keyboard/drag ownership
 * remain in the host through the shared range projection. */
import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { kitMotions } from '../../common/base.js';

export class SpectrumRangeSlider extends AbstractFieldComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:range-slider'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(170,ui.num(props.width,420));
    const min=ui.num(props.minValue,0),max=Math.max(min+1,ui.num(props.maxValue,100));
    const start=Math.max(min,Math.min(max,ui.num(props.startValue,25)));
    const end=Math.max(start,Math.min(max,ui.num(props.endValue,75)));
    const trackX=12,trackW=width-24;
    const lo=trackX+trackW*(start-min)/(max-min),hi=trackX+trackW*(end-min)/(max-min);
    const disabled=!!props.disabled,thick=props.trackStyle==='thick';
    const trackH=thick?8:4,trackY=49-trackH/2;
    const thumbSize=props.thumbStyle==='precise'?16:20;
    const thumbY=49-thumbSize/2;
    const children=[
      SpectrumFoundation.text(`${key}:label`,ui.str(props.label,'Range'),0,0,width-122,28,
        {size:17,strong:true,color:disabled?p.disabled:p.text}),
      SpectrumFoundation.text(`${key}:values`,`${Math.round(start)} – ${Math.round(end)}`,
        width-120,0,120,28,{size:16,align:'right',color:disabled?p.disabled:p.muted}),
      SpectrumFoundation.rect(`${key}:track`,trackX,trackY,trackW,trackH,trackH/2,p.raised),
      SpectrumFoundation.rect(`${key}:fill`,lo,trackY,Math.max(.01,hi-lo),trackH,trackH/2,
        disabled?p.disabled:p.accent),
      ...[['start',lo],['end',hi]].map(([id,x])=>[
        SpectrumFoundation.rect(`${key}:${id}:thumb`,x-thumbSize/2,thumbY,thumbSize,thumbSize,
          thumbSize/2,disabled?p.disabled:p.text,disabled?undefined:p.accent,disabled?0:2)
      ]).flat()
    ];
    return ui.button({key,style:ui.absolute(0,0,width,72,{cursor:SpectrumFoundation.cursor(disabled)}),
      interactive:true,disabled,stateValues:{disabled},stateMotions:{hover:kitMotions.hover,
        focus:kitMotions.focus},
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim() ? {} : {onClick:props.onClick}),children});
  }
}
