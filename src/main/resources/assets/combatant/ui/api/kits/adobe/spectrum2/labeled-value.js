/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';
import { SpectrumFoundation } from './foundation.js';
import { ui } from '../../../ui.js';
import { labelSurface, labelText } from './label-presentation.js';

export class SpectrumLabeledValue extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:labeled-value'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(110,ui.num(props.width,290));
    const orientation=ui.str(props.orientation,'vertical');
    const horizontal=orientation==='horizontal'&&width>=220;
    const label=ui.str(props.label,'Label'),value=ui.str(props.value,'—');
    const quiet=!!props.quiet;
    const labelW=horizontal?Math.min(170,width*.42):width;
    const labelH=horizontal?40:24;
    const height=horizontal?40:70;
    const valueH=horizontal?40:34;
    return labelSurface(key,{width,height,flexDirection:horizontal?'row':'column',
      alignItems:horizontal?'center':'stretch',gap:horizontal?12:4},
      labelText('value',value,{size:quiet?16:18,color:p.text,strong:!quiet,height:valueH,fill:true}),
      {leading:labelText('label',label,{size:15,color:p.muted,strong:!quiet,height:labelH,fill:true})},
      {leading:{width:labelW,height:labelH,overflow:'hidden',clip:true},
        content:horizontal?{flexGrow:1,height:valueH}:{width:'fill',height:valueH}});
  }
}
