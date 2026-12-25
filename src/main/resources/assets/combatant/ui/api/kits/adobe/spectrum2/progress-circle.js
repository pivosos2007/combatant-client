/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { progress } from '../../../progress.js';
import { SpectrumFoundation } from './foundation.js';

export class SpectrumProgressCircle extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:progress-circle'),p=SpectrumFoundation.colors(props.colors);
    const sizes={S:24,M:40,L:64},sizeKey=ui.str(props.size,'M');
    const size=Object.hasOwn(sizes,sizeKey)?sizes[sizeKey]:40;
    const thick=size===24?3:size===40?4:5;
    const min=ui.num(props.minValue,0),max=Math.max(min,ui.num(props.maxValue,100));
    const {fraction}=progress.project(props.indeterminate===true?null:ui.num(props.value,min),min,max);
    const stroke=props.staticColor==='white'?'#FFFFFFFF':props.staticColor==='black'?'#FF000000':p.accent;
    const track=SpectrumFoundation.withOpacity(stroke,.23);
    // The existing dev host patches :value angles directly. Preserve the legacy
    // externally supplied phase projection until common Animation bindings replace it.
    let sample=props.sample;
    if(fraction===null&&sample===undefined&&props.phase!==undefined){
      const phase=((ui.num(props.phase,0)%1)+1)%1;
      sample={startAngle:phase*360-90,sweepAngle:78+42*(.5-.5*Math.cos(phase*4*Math.PI))};
    }
    return progress.radial({key,size,thickness:thick,fraction,track,fill:stroke,
      ...(sample===undefined?{}:{sample})});
  }
}
