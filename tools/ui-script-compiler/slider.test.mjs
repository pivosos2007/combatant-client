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
// Catalog bounds must be representable by the native NumberValue and command codec.
const { settingControl } = await import(new URL('setting-control.js', api));
const nativeBounds = [
  ['int','i32',-2147483648,2147483647,0,[[0.5,10],[0,2147483648],[-2147483649,0]]],
  ['float','f32',-Math.fround(3.4028234663852886e38),Math.fround(3.4028234663852886e38),0,
    [[0,0.1],[0,Number.MAX_VALUE],[1,1+Number.EPSILON]]],
  ['double','f64',-Number.MAX_VALUE,Number.MAX_VALUE,0,[[0,Infinity],[NaN,0],[2,1]]],
];
const nativeDrag = {localX:10,width:10};
for (const [kind,wire,min,max,value,invalid] of nativeBounds) {
  const Catalog = settingControl.defineSlider(kind,1,{},(_props,_scope,c)=>Slider({key:'range',...c}));
  const state = {available:true,revision:0,committed:value,display:value,editing:false,writable:true};
  const base = {key:'amount',state,min,max};
  const mounted = Catalog(base);
  eq(mounted.props.disabled,false);
  eq(mounted.events.click,'@mounted.1.settingEdit');
  eq(range.pointerValue(wire,{...nativeDrag,localX:0},min,max),min);
  eq(range.pointerValue(wire,nativeDrag,min,max),max);
  const draft = Catalog({...base,state:{...state,editing:true,display:max}});
  eq(draft.key,mounted.key);
  eq(draft.props.disabled,false);
  eq(Catalog({...base,min:value,max:value}).props.disabled,true);
  eq(Catalog({...base,state:{...state,writable:false}}).props.disabled,true);
  for (const [lo,hi] of invalid) {
    const before = calls;
    assert.throws(()=>Catalog({...base,min:lo,max:hi}),TypeError);
    eq(calls,before);
    // Bootstrap must not invoke a presentation or consume absent bound data.
    eq(Catalog({key:'amount',state:null}).children.length,0);
    eq(calls,before);
  }
  for(const key of ['state','min','max','value','editing','readOnly','disabled','onClick',
    'onSecondaryClick','onAuxiliaryClick']) {
    assert.throws(()=>settingControl.defineSlider(kind,1,{[key]:undefined},()=>null),TypeError);
    checks++;
  }
}
console.log('slider checks:',checks,'presentation calls:',calls);
