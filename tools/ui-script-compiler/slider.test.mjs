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
const { slider } = await import(new URL('slider.js', api));
const { range } = await import(new URL('range.js', api));
let calls = 0;
const Slider = slider.define('Numeric', { present: (props, projection, scope) => {
  calls++;
  assert.equal(projection.value, range.clamp(props.value, props.min, props.max));
  assert.equal(projection.fraction, range.fraction(props.value, props.min, props.max));
  return {children: [ui.text({key:'value', text:String(projection.value)}),
    ui.text({key:'fraction',text:String(projection.fraction)}), ...scope.children]};
}});
let checks = 0;
const eq = (a,b) => {assert.deepEqual(a,b);checks++;};
const rejects = fn => {assert.throws(fn);checks++;};
const props = {key:'界😀', value:7.5,min:0,max:10,onClick:'@mounted.activate:7'};
for (const [min,max,value] of [[0,10,7.5],[0,10,-1],[0,10,20],[5,5,0],[-0,0,-0],
  [-Number.MAX_VALUE,Number.MAX_VALUE,0],[0,2*Number.MIN_VALUE,Number.MIN_VALUE]]) {
  for(const disabled of [true,false]) for(const readOnly of [true,false]) for(const reducedMotion of [true,false]) {
    const root = Slider({...props,min,max,value,disabled,readOnly,reducedMotion});
    eq(root.type,'button');eq(root.key,'@component:7:Numeric:3:界😀:');
    eq(root.props.interactive,true);eq(root.props.disabled,disabled||readOnly||min===max);
    eq(root.props.stateValues,{disabled:disabled||readOnly||min===max});
    eq(root.events.click,props.onClick);
    eq(root.children[0].props.text,String(range.clamp(value,min,max)));
    eq(root.children[1].props.text,String(range.fraction(value,min,max)));
    for (const child of root.children) {eq(child.props.interactive,false);eq(child.props.pointerEvents,'none');eq(Object.keys(child.events).length,0);}
    if (reducedMotion) for (const signal of ['hover','press','focus','focusVisible','disabled']) eq(root.props.stateMotions[signal].durationMs,0);
  }
}
const jsx = ui.h(Slider, props, ui.text({text:'slot'}));
eq(jsx.key, Slider(props).key);eq(jsx.children[2].props.text,'slot');
for(const patch of [{value:null},{value:1n},{value:NaN},{value:Infinity},{min:11},{max:Infinity},
  {min:'0'},{disabled:1},{readOnly:null},{onClick:''},{onSecondaryClick:'other'},{onAuxiliaryClick:'other'}]) {
  const before = calls;
  rejects(()=>Slider({...props,...patch}));eq(calls,before);
}
rejects(()=>Slider({...props,modifiers:[node=>({...node,events:{click:'replacement'}})]}));
rejects(()=>Slider({...props,modifiers:[node=>({...node,props:{...node.props,disabled:true}})]}));
rejects(()=>slider.define('bad',{present:()=>({}),unknown:true}));
rejects(()=>slider.define('bad',{present:null}));
const Bad = slider.define('bad',{present:()=>({children:ui.button({onClick:'nested'})})});
rejects(()=>Bad(props));
console.log('slider checks:',checks,'presentation calls:',calls);
