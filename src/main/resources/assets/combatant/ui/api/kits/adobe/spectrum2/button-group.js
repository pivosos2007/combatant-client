/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { SpectrumButton } from './button.js';
import { renderGroup } from './group-presentation.js';

export class SpectrumButtonGroup extends AbstractActionComponent {
  static render(props={}) {
    const key=ui.str(props.key,'s2:button-group');
    const width=Math.max(100,ui.num(props.width,440));
    const requested=ui.str(props.size,'M'),sizes={XS:32,S:32,M:40,L:48,XL:56,small:32,medium:40,large:48,extraLarge:56};
    const size=Object.hasOwn(sizes,requested)?requested:'M',height=sizes[size];
    const gap=Math.max(0,ui.num(props.gap,12));
    return renderGroup({key,items:props.items??[],mode:'none',selected:[],
      disabled:!!props.disabled,readOnly:!!props.readOnly,width,height,minWidth:80,gap,rowGap:gap,
      vertical:props.orientation==='vertical',justified:!!props.justified,connected:false,radius:7,
      widthOf:item=>Math.max(80,ui.num(item.width,132)),
      render:(item,view)=>SpectrumButton.render({label:item.label,size,variant:item.variant,
        outline:!!item.outline,colors:props.colors,...view})});
  }
}
