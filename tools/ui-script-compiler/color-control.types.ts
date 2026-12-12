/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { colorControl, type UiColorControlProps } from '../../src/main/resources/assets/combatant/ui/api/color-control.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
const Control = colorControl.define<{label: string}>('color', {
  present: (props, projection, scope) => ({children: [ui.text({text: props.label + projection.hex}),
    ui.box({key: scope.localKey, ...paint.linear(projection.transparent, projection.opaque)})]}),
});
const props: UiColorControlProps = {value: -2147483648, channel:'alpha', hueHint:30, supportsAlpha:true, onClick:'activate'};
Control({...props,label:'Opacity',key:'alpha'});
// @ts-expect-error a resolved color is a signed numeric value, not a string
Control({...props,label:'Opacity',value:'#80000000'});
// @ts-expect-error the host must supply a finite hue hint
Control({value:0,channel:'alpha',supportsAlpha:true,onClick:'activate',label:'Opacity'});
// @ts-expect-error unsupported channels
Control({...props,label:'Opacity',channel:'red'});
// @ts-expect-error only primary activation is supported
Control({...props,label:'Opacity',onSecondaryClick:'other'});
// @ts-expect-error color projections are read-only
colorControl.project(0,0).alphaByte = 12;
