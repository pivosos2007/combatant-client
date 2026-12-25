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

// Semantic colors are intentional sRGB approximations for Combatant's dark palette.
// Never infer semantic severity from the displayed text.
const tones=Object.freeze({
  neutral:'#FFD4D4D4',accent:'#FF7394FF',informative:'#FF76ACFA',
  positive:'#FF67C58A',notice:'#FFF2BF55',negative:'#FFF8796E',
  gray:'#FFC0C0C0',red:'#FFF8796E',orange:'#FFF19B60',yellow:'#FFF2CF69',
  chartreuse:'#FFD0D86A',celery:'#FFB7DC81',green:'#FF67C58A',
  seafoam:'#FF71D2AC',cyan:'#FF71CCD9',blue:'#FF76ACFA',
  indigo:'#FF9699F6',purple:'#FFBBA0F7',fuchsia:'#FFE49DD6',
  magenta:'#FFE69AC7',pink:'#FFEC9CAF',turquoise:'#FF68D3C8',
  brown:'#FFCCAF91',cinnamon:'#FFD4A17D',silver:'#FFC8CFD7'
});
const sizes=Object.freeze({S:[24,13,11],M:[28,14,13],L:[32,16,15],XL:[36,17,17]});
export class SpectrumBadge extends AbstractSurfaceComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:badge'),p=SpectrumFoundation.colors(props.colors);
    const size=ui.str(props.size,'S');
    const [height,font,padding]=Object.hasOwn(sizes,size)?sizes[size]:sizes.S;
    const label=ui.str(props.label,'Badge');
    const width=props.width==null?'fit':Math.max(height,ui.num(props.width,height));
    const variant=ui.str(props.variant,'neutral');
    const tone=Object.hasOwn(tones,variant)?tones[variant]:tones.neutral;
    const fillStyle=ui.str(props.fillStyle,'bold');
    const bold=fillStyle!=='subtle'&&fillStyle!=='outline';
    const textColor=bold?p.background:tone;
    const surface=fillStyle==='outline'?'#00000000':bold?tone:
      SpectrumFoundation.withOpacity(tone,.17);
    const fixed=typeof width==='number';
    return labelSurface(key,{width,height,minWidth:height,paddingX:padding,
      backgroundColor:surface,borderRadius:Math.min(9,height*.3),
      ...(fillStyle==='outline'?{borderColor:tone,borderWidth:1}:{}),justifyContent:'center'},
      labelText('text',label,{size:font,strong:true,color:textColor,align:'center',height,fill:fixed}),
      undefined,fixed?{content:{flexGrow:1}}:undefined);
  }
}
