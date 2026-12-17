/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { gradient, type UiGradientStop } from '../../src/main/resources/assets/combatant/ui/api/gradient.js';
import { materials } from '../../src/main/resources/assets/combatant/ui/api/materials.js';
import { ui } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const stops = [{color:'#FFFFFF'},{color:'#FF000000',at:.5},{color:'#00FFFFFF'}] as const satisfies readonly UiGradientStop[];
const linear = gradient.linear(stops,{angle:90,offset:4});
const radial = gradient.radial(stops,{radiusX:.8,spread:'repeat'});
const conic = gradient.conic(stops,{interpolation:'premultiplied-linear-srgb'});
ui.modify(ui.panel(),gradient.background(linear),gradient.border(radial));
ui.modify(ui.panel(),gradient.background(conic));
ui.modify(ui.shape({props:{shape:'box',strokeWidth:3}}),gradient.fill(linear),gradient.stroke(radial));
// @ts-expect-error a shape fill is still a descriptor, not a native binding
gradient.fill({binding:42});
// @ts-expect-error immutable stops
linear.stops[0].at = 1;
const mixed = [{color:'#FFFFFF',at:{fraction:.25,px:8}}, {color:'#000000'}] as const satisfies readonly UiGradientStop[];
ui.modify(ui.panel(),gradient.background(gradient.linear(mixed)),gradient.border(gradient.radial(mixed)));
// @ts-expect-error mixed positions require a non-repeating gradient
gradient.linear(mixed,{spread:'repeat'});
// @ts-expect-error conic stops require angular domain fractions
gradient.conic(mixed);
// @ts-expect-error mixed positions require both units
gradient.linear([{color:'#FFFFFF',at:{px:8}}]);
// @ts-expect-error no arbitrary stop length field
gradient.linear([{color:'#FFFFFF',length:8}]);
// @ts-expect-error conic does not accept a linear offset
gradient.conic(stops,{offset:4});
// @ts-expect-error no fabricated spread mode
gradient.radial(stops,{spread:'reflect'});
// @ts-expect-error no native resource handle
gradient.background({texture:42});

const family = materials.define({id:'test:shape',parameters:[
  {name:'strength',unit:'FRACTION',kind:'float',defaultValue:.5,range:[0,1]}],
  defaultInputs:{lighting:'NONE',explicitBackdrop:false,materialTexture:false}});
ui.modify(ui.shape({props:{shape:'box',fill:'#ffffff',strokeWidth:3}}),
  family.shape({strength:.25}),gradient.stroke(radial));
family.shape();
// @ts-expect-error a material override cannot select a native resource
family.shape({texture:'foreign'});
// @ts-expect-error material parameter types come from the supplied metadata
family.shape({strength:'0.25'});
