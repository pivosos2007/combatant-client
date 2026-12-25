/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumToggleButton } from './toggle-button.js';
import { renderGroup } from './group-presentation.js';

export class SpectrumToggleButtonGroup extends AbstractActionComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:toggle-group'),p=SpectrumFoundation.colors(props.colors);
    const width=Math.max(85,ui.num(props.width,420));
    const compact=props.density==='compact',quiet=!!props.quiet,connected=compact&&!quiet;
    const mode=props.selectionMode??'multiple';
    const requested=ui.str(props.size,'M').toUpperCase(),sizes={XS:24,S:32,M:40,L:48,XL:56};
    const size=Object.hasOwn(sizes,requested)?requested:'M',height=sizes[size];
    return renderGroup({key,items:props.items??[],mode,selected:mode==='none'?[]:props.selectedIds??[],
      disabled:!!props.disabled,readOnly:!!props.readOnly,width,height,minWidth:Math.max(66,height),
      gap:compact?0:8,rowGap:compact?7:8,vertical:props.orientation==='vertical',
      justified:!!props.justified,connected,radius:8,border:p.border,frameName:'outline',
      widthOf:item=>Math.max(66,ui.num(item.width,ui.str(item.label,'').length*8+32)),
      render:(item,view)=>SpectrumToggleButton.render({size,quiet,connected,colors:p,
        emphasized:!!props.emphasized,label:item.label,...view})});
  }
}
