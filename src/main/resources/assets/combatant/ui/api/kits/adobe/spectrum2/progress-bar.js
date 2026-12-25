/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { progress } from '../../../progress.js';
import { SpectrumFoundation } from './foundation.js';

export class SpectrumProgressBar extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:progress'),palette=SpectrumFoundation.colors(props.colors);
    const width=Math.max(100,ui.num(props.width,420));
    const min=ui.num(props.min,0),max=Math.max(min,ui.num(props.max,100));
    const {fraction}=progress.project(props.indeterminate===true?null:ui.num(props.value,min),min,max);
    const height=props.size==='S'?4:props.size==='L'?10:6;
    const label=ui.text({key:`${key}:label`,text:props.label||'Progress',verticalAlign:'center',interactive:false,
      style:{fontFamily:'SourceSans3',fontWeight:600,height:28,flexBasis:0,flexGrow:1,
        flexShrink:1,minWidth:0,fontSize:16,lineHeight:22,color:palette.text,whiteSpace:'nowrap',textOverflow:'clip',maxLines:1}});
    const value=ui.text({key:`${key}:value`,text:ui.str(props.valueLabel,fraction===null?'':`${Math.round(fraction*100)}%`),
      verticalAlign:'center',interactive:false,style:{fontFamily:'SourceSans3',fontWeight:400,width:80,height:28,
        flexShrink:0,fontSize:16,lineHeight:22,color:palette.muted,textAlign:'right',whiteSpace:'nowrap',textOverflow:'clip',maxLines:1}});
    const header=ui.row({key:`${key}:header`,style:{width:'fill',height:28,alignItems:'center'},
      interactive:false,children:[label,value]});
    return progress.surface({key,width,height:54,direction:'column',gap:11,children:[header,
      progress.linear({key:`${key}:paint`,width,height,fraction,track:palette.raised,fill:palette.accent,
        ...(props.segment===undefined?{}:{segment:props.segment})})]});
  }
}
