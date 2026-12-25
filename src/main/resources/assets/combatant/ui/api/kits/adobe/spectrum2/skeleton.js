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

export class SpectrumSkeleton extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:skeleton'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(20,ui.num(props.width,300));
    const variant=ui.str(props.variant,'text');
    const color=props.quiet?'#FF383838':p.disabledSurface;
    if(variant==='circle'){
      const d=Math.min(width,Math.max(20,ui.num(props.height,width)));
      return progress.surface({key,width:d,height:d,children:[
        ui.circle({key:`${key}:circle`,style:{width:d,height:d},fill:color,interactive:false})]});
    }
    if(variant==='rectangle'){
      const height=Math.max(8,ui.num(props.height,100));
      const radius=Math.max(0,Math.min(height/2,ui.num(props.radius,8)));
      return progress.surface({key,width,height,children:[
        ui.shape({key:`${key}:rectangle`,shape:'rounded',style:{width,height},radius,fill:color,interactive:false})]});
    }
    const lines=Math.max(1,Math.min(6,Math.round(ui.num(props.lines,3))));
    const lineHeight=Math.max(8,ui.num(props.lineHeight,13));
    const gap=Math.max(4,ui.num(props.gap,10));
    return progress.surface({key,width,height:lines*lineHeight+(lines-1)*gap,direction:'column',gap,
      children:Array.from({length:lines},(_,i)=>ui.shape({key:`${key}:line:${i}`,shape:'rounded',
        style:{width:i===lines-1&&lines>1?'64%':'fill',height:lineHeight,flexShrink:0},
        radius:4,fill:color,interactive:false}))});
  }
}
