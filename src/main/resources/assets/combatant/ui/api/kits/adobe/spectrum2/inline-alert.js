/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';
import { SpectrumFoundation } from './foundation.js';
import { ui } from '../../../ui.js';
import { message } from '../../../message.js';
import { messageText, messageActions } from './message-presentation.js';

export class SpectrumInlineAlert extends AbstractSurfaceComponent {
  static height(props={}) {
    const width=Math.max(230,ui.num(props.width,440));
    return (width<340?154:126)+(props.actionLabel?49:0);
  }
  static render(props={}) {
    const key=ui.str(props.key,'s2:inline-alert'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(230,ui.num(props.width,440));
    const height=SpectrumInlineAlert.height(props);
    const variant=ui.str(props.variant,'neutral');
    const tones={neutral:p.border,informative:p.accent,positive:'#FF4CAF82',
      notice:'#FFF6B44D',negative:p.danger};
    const tone=Object.hasOwn(tones,variant)?tones[variant]:p.border;
    const style=['border','subtleFill','boldFill'].includes(props.fillStyle)?props.fillStyle:'border';
    const radius=9;
    const bold=style==='boldFill';
    const background=bold?tone:p.surface;
    const foreground=bold&&variant==='notice'?'#FF1D1D1D':p.text;
    const subdued=bold?foreground:p.muted;
    const children=[
      SpectrumFoundation.rect(`${key}:surface`,0,0,width,height,radius,
        background,style==='border'?tone:undefined,style==='border'?2:0)
    ];
    if(style==='subtleFill')children.push(
      SpectrumFoundation.rect(`${key}:tint`,0,0,width,height,radius,
        SpectrumFoundation.withOpacity(tone,.13)));
    if(variant!=='neutral'){
      children.push(ui.stack({key:`${key}:accent-clip`,
        style:ui.absolute(0,0,4,height,{clip:true,overflow:'hidden'}),interactive:false,
        children:[SpectrumFoundation.rect(`${key}:accent`,0,0,width,height,radius,
          bold?SpectrumFoundation.withOpacity(foreground,.36):SpectrumFoundation.withOpacity(tone,.96))]}));
    }
    const pad=20, headingHeight=width<340?51:35;
    const icons={informative:'spectrum2/alert-info',positive:'check',
      notice:'alert-warning',negative:'alert-error'};
    const icon=Object.hasOwn(icons,variant)?icons[variant]:undefined;
    const heading=ui.row({key:'heading',style:{width:'fill',height:headingHeight,gap:6,alignItems:'start'},
      interactive:false,children:[messageText(`${key}:heading`,props.title||'Information',{
        size:18,strong:true,color:foreground,height:headingHeight,
        style:{width:'auto',flexBasis:0,flexGrow:1,flexShrink:1,minWidth:0}}),
      icon?ui.svg({key:`${key}:icon`,asset:icon,tint:bold?foreground:tone,interactive:false,
        style:{width:23,height:23,flexShrink:0,marginTop:5}}):null]});
    const action=props.actionLabel?messageActions([{id:'action',label:props.actionLabel,
      variant:bold?'primary':'secondary',onClick:props.onAction}],{width:Math.min(140,width-40),
      size:'S',colors:p,disabled:!!props.disabled,readOnly:!!props.readOnly,
      reducedMotion:props.reducedMotion??false}):{height:0};
    const bodyHeight=height-26-headingHeight-5-(action.height?action.height+5:0);
    return message.surface({key,width,height,background:children,
      flowStyle:{paddingX:pad,paddingTop:15,paddingBottom:11},contentStyle:{gap:5},
      heading,body:messageText(`${key}:content`,props.description||'',{size:15,color:subdued,
        height:bodyHeight,lines:4}),actions:action.node});
  }
}
