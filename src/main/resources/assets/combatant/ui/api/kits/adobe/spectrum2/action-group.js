/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumActionButton } from './action-button.js';
import { renderGroup } from './group-presentation.js';

export class SpectrumActionGroup extends AbstractActionComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:action-group'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(64,ui.num(props.width,380));
    const compact=props.density==='compact',quiet=!!(props.isQuiet??props.quiet);
    const connected=compact&&!quiet;
    const mode=props.enableSelection===false?'none':props.selectionMode??'none';
    const requested=ui.str(props.size,'M').toUpperCase(),sizes={XS:24,S:32,M:36,L:44,XL:52};
    const size=Object.hasOwn(sizes,requested)?requested:'M',height=sizes[size];
    return renderGroup({key,items:props.items??[],mode,selected:mode==='none'?[]:props.selectedIds??[],
      disabled:!!(props.isDisabled??props.disabled),readOnly:!!props.readOnly,width,height,minWidth:44,
      gap:compact?0:8,rowGap:compact?7:8,vertical:props.orientation==='vertical',
      justified:!!(props.isJustified??props.justified),connected,radius:7,border:p.border,frameName:'frame',
      widthOf:item=>Math.max(44,ui.num(item.width,Math.max(72,ui.str(item.label,'').length*8+32))),
      render:(item,view)=>SpectrumActionButton.render({size,quiet,connected,colors:p,
        emphasized:!!(props.isEmphasized??props.emphasized),icon:item.icon,label:item.label,...view})});
  }
}
