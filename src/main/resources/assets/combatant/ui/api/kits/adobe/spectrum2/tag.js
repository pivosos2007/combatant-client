/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Spectrum 2-inspired implementation; not Adobe source code. */
// TODO: Compose optional remove/action buttons through shared activation when the tag group is migrated.
import { SpectrumFoundation } from './foundation.js';
import { ui } from '../../../ui.js';
import { labelSurface, labelText } from './label-presentation.js';
export class SpectrumTag {
  static render(props={}) {
    const key=ui.str(props.key,'s2:tag'),p=SpectrumFoundation.colors(props.colors),
      w=Math.max(48,ui.num(props.width,96));
    return labelSurface(key,{width:w,height:28,paddingX:8,backgroundColor:p.raised,
      borderColor:p.border,borderWidth:1,borderRadius:6,justifyContent:'center'},
      labelText('text',props.label||'Tag',{size:14,color:p.text,align:'center',height:28,fill:true}),
      undefined,{content:{flexGrow:1}});
  }
}
