/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
const { color } = await import(new URL('paint.js', api));
const { colorControl } = await import(new URL('color-control.js', api));
let checks = 0;
const eq = (a, b) => { assert.deepEqual(a, b); checks++; };
const bad = f => { assert.throws(f, TypeError); checks++; };
let seed = 12345678;
for (let j = 0; j < 8192; j++) {
  seed = (Math.imul(seed, 1664525) + 1013904223) | 0;
  const p = colorControl.project(seed, 123);
  eq(color.toArgbInt(p.hex), seed);
  eq(color.toArgbInt(color.fromHsv(p.hue, p.saturation, p.brightness, p.alpha)), seed);
  eq(p.alphaByte, seed >>> 24);
  eq(p.opaque.slice(3), p.hex.slice(3));
  eq(p.transparent.slice(3), p.hex.slice(3));
  eq(p.opaque.slice(0, 3), '#FF');
  eq(p.transparent.slice(0, 3), '#00');
  eq(p.hueFraction >= 0 && p.hueFraction <= 1, true);
  eq(p.alphaFraction >= 0 && p.alphaFraction <= 1, true);
  eq(p.areaX >= 0 && p.areaX <= 1 && p.areaY >= 0 && p.areaY <= 1, true);
  eq(Object.isFrozen(p), true);
}
for (const gray of [0, 1, 127, 255]) for (const hint of [-720, -25, 0, 120, 360, 760, Number.MAX_VALUE]) {
  const p = colorControl.project(0x80000000 | gray << 16 | gray << 8 | gray, hint);
  eq(p.hue, color.wrapHue(hint));
  eq(p.saturation, 0);
}
const C = colorControl.define('Color', {present: (p, view, s) => ({children: [
  ui.text({text:view.hex}), ui.text({text:p.channel}), ...s.children]})});
const base = {key:'界😀', value:0x806699cc | 0, hueHint:20, supportsAlpha:true, channel:'alpha', onClick:'@mounted.activate:7'};
for (const channel of ['hue','alpha','area']) for (const supportsAlpha of [true,false])
for (const disabled of [true,false]) for (const readOnly of [true,false]) for (const reducedMotion of [true,false]) {
  const root = C({...base,channel,supportsAlpha,disabled,readOnly,reducedMotion});
  eq(root.type,'button'); eq(root.key,'@component:5:Color:3:界😀:'); eq(root.events.click,base.onClick);
  eq(root.props.disabled,disabled||readOnly||(channel==='alpha'&&!supportsAlpha));
  eq(root.props.stateValues.disabled,root.props.disabled);
  eq(root.children[0].props.text,'#806699CC'); eq(root.children[1].props.text,channel);
  for(const child of root.children) {
    eq(child.props.interactive,false); eq(child.props.pointerEvents,'none'); eq(Object.keys(child.events).length,0);
  }
  if(reducedMotion) for(const signal of ['hover','press','focus','focusVisible','disabled']) {
    eq(root.props.stateMotions[signal].durationMs,0);
  }
}
eq(ui.h(C,base,ui.text({text:'slot'})).children[2].props.text,'slot');
for(const patch of [{value:null},{value:1n},{value:0xffffffff},{value:-2147483649},{value:1.5},
  {hueHint:NaN},{hueHint:undefined},{channel:'bad'},{supportsAlpha:undefined},{disabled:1},{readOnly:null},
  {onClick:''},{onSecondaryClick:'extra'},{onAuxiliaryClick:'extra'}]) bad(()=>C({...base,...patch}));
bad(()=>C({...base,modifiers:[n=>({...n,events:{click:'bad'}})]}));
bad(()=>colorControl.define('bad',{present:()=>({}),unknown:1}));
const Bad = colorControl.define('bad',{present:()=>({children:ui.button({onClick:'nested'})})});
bad(()=>Bad(base));
console.log(`color control: ${checks} checks`);
