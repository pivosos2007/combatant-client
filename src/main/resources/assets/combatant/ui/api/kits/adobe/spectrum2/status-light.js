/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { SpectrumFoundation } from './foundation.js';
import { ui } from '../../../ui.js';
import { labelSurface, labelText } from './label-presentation.js';
export class SpectrumStatusLight extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:status'),p=SpectrumFoundation.colors(props.colors);
    const tones={positive:'#FF4CAF82',notice:'#FFF6B44D',negative:p.danger,
      informative:p.accent,neutral:p.muted};
    const tone=Object.hasOwn(tones,props.variant)?tones[props.variant]:p.muted;
    const w=Math.max(70,ui.num(props.width,160));
    return labelSurface(key,{width:w,height:28,paddingLeft:1,gap:8},
      labelText('text',props.label||'Status',{size:16,color:p.text,height:28,fill:true}),
      {leading:ui.circle({key:'dot',style:{width:10,height:10},fill:tone,interactive:false})},
      {content:{flexGrow:1}});
  }
}
