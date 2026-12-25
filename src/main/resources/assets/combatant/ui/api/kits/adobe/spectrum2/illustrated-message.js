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

export class SpectrumIllustratedMessage extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:illustrated-message');
    const p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(220,ui.num(props.width,500));
    const size=ui.str(props.size,'M').toUpperCase();
    const scale=size==='S'?.8:size==='L'?1.18:1;
    const horizontal=props.orientation==='horizontal'&&width>=470;
    const imageSize=Math.round(118*scale);
    const textW=horizontal?width-imageSize-48:width-24;
    const buttons=props.actions===undefined?[]:props.actions;
    const action=messageActions(buttons,{width:Math.min(textW,290),colors:p,
      disabled:!!props.disabled,readOnly:!!props.readOnly,reducedMotion:props.reducedMotion??false,
      center:!horizontal});
    const buttonH=Math.max(40,action.height);
    const height=horizontal?Math.max(imageSize+56,126+buttonH+12):imageSize+27+96+buttonH+12;
    const iconX=0,iconY=0;
    const nodes=[
      // Background uses Spectrum's semantic fill, with geometric accent details.
      ui.circle({key:`${key}:illustration:halo`,style:ui.absolute(iconX,iconY,imageSize,imageSize),
        fill:'#FF344671',interactive:false}),
      SpectrumFoundation.rect(`${key}:illustration:sheet`,iconX+imageSize*.25,iconY+imageSize*.16,
        imageSize*.52,imageSize*.66,8,p.raised,'#FF7C9BFF',2),
      SpectrumFoundation.rect(`${key}:illustration:line:1`,iconX+imageSize*.34,iconY+imageSize*.37,
        imageSize*.31,4,2,p.muted),
      SpectrumFoundation.rect(`${key}:illustration:line:2`,iconX+imageSize*.34,iconY+imageSize*.48,
        imageSize*.25,4,2,p.muted),
      ui.circle({key:`${key}:illustration:badge`,style:ui.absolute(iconX+imageSize*.6,
        iconY+imageSize*.60,imageSize*.27,imageSize*.27),fill:p.accent,interactive:false}),
      SpectrumFoundation.text(`${key}:illustration:plus`,'+',iconX+imageSize*.6,
        iconY+imageSize*.6,imageSize*.27,imageSize*.27,{size:20*scale,strong:true,align:'center',color:p.onAccent}),
    ];
    const align=horizontal?'left':'center';
    return message.surface({key,width,height,direction:horizontal?'row':'column',
      flowStyle:{paddingX:12,paddingTop:horizontal?14:12,paddingBottom:12,
        gap:horizontal?24:15,alignItems:'center'},
      mediaStyle:{width:imageSize,height:imageSize},media:nodes,
      contentStyle:{gap:4},heading:messageText(`${key}:heading`,props.title||'No items yet',
        {size:size==='L'?23:20,strong:true,color:p.text,height:35,align}),
      body:messageText(`${key}:description`,props.description||'',{size:16,color:p.muted,
        height:52,align}),actions:action.node,
      regionStyles:{footer:{justifyContent:horizontal?'start':'center'}}});
  }
}
