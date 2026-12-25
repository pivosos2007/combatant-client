/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { avatar } from '../../../avatar.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumAvatar } from './avatar.js';

// A default tone follows identity, not the current array position.
function stableTone(key) {
  const text=typeof key+':'+String(key);
  let hash=0;
  for(let i=0;i<text.length;i++)hash=Math.imul(hash,31)+text.charCodeAt(i)|0;
  return hash;
}
const Group=avatar.defineGroup('spectrum2:avatar-group',{
  renderMember(item,key,size,ctx){
    return SpectrumAvatar.render({key:'avatar',name:item.name,initials:item.initials,guest:item.guest,
      asset:item.asset,tone:item.tone??stableTone(key),size,disabled:ctx.disabled||!!item.disabled,
      colors:ctx.palette,showStroke:true,strokeColor:ctx.palette.background});
  },
  renderOverflow(hidden,size,ctx){
    const p=ctx.palette;
    return avatar.surface({key:'more',size,
      background:ui.circle({key:'disc',style:ui.absolute(0,0,size,size),fill:p.raised,
        stroke:p.background,strokeWidth:2,interactive:false}),
      content:SpectrumFoundation.text('count',`+${hidden}`,2,0,size-4,size,
        {size:size<30?11:13,strong:true,color:p.text,align:'center'})});
  }
});
export class SpectrumAvatarGroup extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:avatar-group'),p=SpectrumFoundation.colors(props.colors);
    const size=Math.max(16,Math.min(40,ui.num(props.size,32)));
    const max=Math.max(1,Math.floor(ui.num(props.maxVisible,5)));
    const label=ui.str(props.label,'');
    const textWidth=label?Math.max(80,ui.num(props.labelWidth,170)):0;
    return Group({key,items:props.items===undefined?[]:props.items,size,overlap:Math.round(size*.26),
      maxVisible:max,context:{palette:p,disabled:!!props.disabled},label:label?ui.text({key:'text',
        text:label,verticalAlign:'center',interactive:false,style:{fontFamily:'SourceSans3',fontWeight:400,width:textWidth,
          height:size,fontSize:16,lineHeight:22,color:p.muted,whiteSpace:'nowrap',textOverflow:'clip'}}):undefined});
  }
}
