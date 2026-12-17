/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json',api),'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const {ui} = await import(new URL('ui.js',api));
const {gradient} = await import(new URL('gradient.js',api));
const stops = [{color:'#aabbcc'},{color:'#80ff0000',at:.25},{color:'#fff000',at:.25},{color:'#ffffff'}];
const linear = gradient.linear(stops,{angle:0,offset:2});
assert.deepEqual(linear.stops, [{color:'#FFAABBCC',at:null},{color:'#80FF0000',at:.25},
  {color:'#FFFFF000',at:.25},{color:'#FFFFFFFF',at:null}]);
assert.equal(Object.isFrozen(linear),true);
assert.equal(Object.isFrozen(linear.stops),true);
assert.equal(Object.isFrozen(linear.stops[0]),true);
const radial = gradient.radial(stops,{centerX:.2,radiusX:.7,spread:'repeat'});
const conic = gradient.conic(stops,{angle:45,interpolation:'straight-srgb'});
assert.equal(radial.radiusX,Math.fround(.7));
assert.equal(conic.angle,45);
const background = gradient.background(linear), border = gradient.border(radial);
stops[0].color = '#123456';
const original = ui.panel({key:'box',meta:{marker:true},style:{borderWidth:3},children:[ui.text('label')]});
const result = ui.modify(original,background,border);
assert.equal(result.key,original.key);
assert.equal(result.children,original.children);
assert.equal(result.style,original.style);
assert.equal(result.meta.marker,true);
assert.equal(result.meta.gradientPaint.background.stops[0].color,'#FFAABBCC');
assert.equal(result.meta.gradientPaint.border.kind,'radial');
assert.equal(original.meta.gradientPaint,undefined);
assert.equal(result.props.backgroundPaint,undefined);
assert.equal(result.props.borderPaint,undefined);
assert.throws(()=>ui.modify(original,background,background),TypeError);
assert.throws(()=>ui.modify(ui.text('label'),background),TypeError);
assert.throws(()=>ui.modify(ui.panel({props:{backgroundPaint:{}}}),background),TypeError);
let reads=0;
const accessor=Object.defineProperty([],0,{enumerable:true,get(){reads++;return stops[0];}});
assert.throws(()=>gradient.linear(accessor),TypeError);
assert.throws(()=>gradient.linear([{get color(){reads++;return '#ffffff';}}]),TypeError);
assert.equal(reads,0);
for (const values of [[],new Array(2),new Array(257).fill({color:'#fff000'}),
  Object.assign([{color:'#ffffff'}],{extra:true}),[{color:'#ffffff',at:Infinity}],
  [{color:'#ffffff',at:'50%'}],[{color:'#ffffff',length:12}],[{color:'#fff'}]]) {
  assert.throws(()=>gradient.linear(values));
}
assert.throws(()=>gradient.radial(stops,{radiusX:0}),RangeError);
assert.throws(()=>gradient.conic(stops,{offset:3}),TypeError);
assert.throws(()=>gradient.linear([{color:'#ffffff'}],{spread:'repeat'}),RangeError);
assert.throws(()=>gradient.linear([{color:'#ffffff',at:1},{color:'#ffffff',at:0}],{spread:'repeat'}),RangeError);
assert.throws(()=>gradient.background({...linear,kind:'radial'}),TypeError);
assert.throws(()=>gradient.background({...linear,offset:undefined,extra:true}),TypeError);
assert.equal(gradient.linear([{color:'#ffffff',at:-1},{color:'#ffffff',at:2}]).stops[0].at,-1);
const shape = ui.shape({key:'shape',props:{shape:'box',strokeWidth:3},meta:{marker:true}});
const shapePaint = ui.modify(shape,gradient.fill(linear),gradient.stroke(radial));
assert.equal(shapePaint.type,'shape');
assert.equal(shapePaint.key,shape.key);
assert.equal(shapePaint.meta.marker,true);
assert.equal(shapePaint.meta.gradientPaint.fill.kind,'linear');
assert.equal(shapePaint.meta.gradientPaint.stroke.kind,'radial');
assert.equal(shape.meta.gradientPaint,undefined);
assert.equal(shapePaint.props.fill,undefined);
assert.equal(shapePaint.props.stroke,undefined);
assert.throws(()=>ui.modify(shape,background),TypeError);
assert.throws(()=>ui.modify(original,gradient.fill(linear)),TypeError);
assert.throws(()=>ui.modify(shape,gradient.stroke(radial),gradient.stroke(linear)),TypeError);
assert.throws(()=>ui.modify(ui.shape({props:{shape:'box',fill:'#ffffff'}}),gradient.fill(linear)),TypeError);
const strokeOnly = ui.modify(ui.shape({props:{shape:'box',fill:'#ffffff'}}),gradient.stroke(radial));
assert.equal(strokeOnly.props.fill,'#ffffff');
assert.equal(strokeOnly.meta.gradientPaint.stroke.kind,'radial');
const position = {fraction:.25,px:10};
const mixedStops = [{color:'#000000'},{color:'#80FF0000',at:position},
  {color:'#00FF00',at:{fraction:.25,px:10}},{color:'#FFFFFF'}];
const mixed = gradient.linear(mixedStops,{angle:0});
const radialMixed = gradient.radial(mixedStops,{radiusX:.5});
position.px = 99;
assert.deepEqual(mixed.stops[1].at,{fraction:.25,px:10});
assert.equal(Object.isFrozen(mixed.stops[1].at),true);
assert.equal(ui.modify(original,gradient.background(mixed)).meta.gradientPaint.background.stops[1].at.px,10);
assert.equal(ui.modify(shape,gradient.stroke(radialMixed)).meta.gradientPaint.stroke.stops[1].at.px,10);
assert.deepEqual(gradient.linear([{color:'#FFFFFF',at:{fraction:-.25,px:-5}}]).stops[0].at,
  {fraction:-.25,px:-5});
assert.throws(()=>gradient.conic(mixedStops),TypeError);
assert.throws(()=>gradient.linear(mixedStops,{spread:'repeat'}),TypeError);
assert.throws(()=>gradient.radial([{color:'#FFFFFF',at:{fraction:0,px:0}}],{spread:'repeat'}),TypeError);
for (const at of [{px:1},{fraction:0},{fraction:0,px:1,extra:true},
  {fraction:null,px:1},{fraction:0,px:'4px'},{fraction:0,px:Infinity},
  {fraction:0,px:1e40},[],{get fraction(){reads++;return 0;},px:1}]) {
  assert.throws(()=>gradient.linear([{color:'#FFFFFF',at}]),TypeError);
}
assert.equal(reads,0);
const {materials} = await import(new URL('materials.js',api));
const family = materials.define({id:'test:shape',parameters:[
  {name:'strength',unit:'FRACTION',kind:'float',defaultValue:.5,range:[0,1]}],
  defaultInputs:{lighting:'NONE',explicitBackdrop:false,materialTexture:false}});
const shapeValues = {strength:.25};
const materialModifier = family.shape(shapeValues);
shapeValues.strength = .75;
const materialSource = ui.shape({key:'material',props:{shape:'box',fill:'#ffffff',strokeWidth:3},meta:{marker:true}});
const materialStroke = ui.modify(materialSource,materialModifier,gradient.stroke(radial));
assert.equal(materialStroke.key,materialSource.key);
assert.equal(materialStroke.props.fill,'#ffffff');
assert.equal(materialStroke.props.material,undefined);
assert.equal(materialStroke.meta.marker,true);
assert.deepEqual(materialStroke.meta.overrides,{strength:.25});
assert.equal(Object.isFrozen(materialStroke.meta.overrides),true);
assert.equal(materialStroke.meta.gradientPaint.stroke.kind,'radial');
assert.equal(materialSource.meta.overrides,undefined);
assert.equal(materialSource.meta.gradientPaint,undefined);
assert.deepEqual(ui.modify(materialSource,family.shape()).meta.overrides,{});
assert.throws(()=>ui.modify(original,family.shape()),TypeError);
assert.throws(()=>ui.modify(materialSource,family.background()),TypeError);
assert.throws(()=>ui.modify(materialSource,materialModifier,family.shape()),TypeError);
assert.throws(()=>ui.modify(ui.shape({props:{shape:'box',material:{}}}),family.shape()),TypeError);
assert.throws(()=>family.shape({strength:2}),RangeError);
// Material and variable-stop fill target the same native channel, irrespective
// of modifier order. Independent stroke/border must survive both orders.
for (const [source, material, conflicting, independent, independentSlot] of [
  [original, family.background(), background, border, 'border'],
  [shape, family.shape(), gradient.fill(linear), gradient.stroke(radial), 'stroke'],
]) {
  for (const modifiers of [[material,conflicting],[conflicting,material]]) {
    assert.throws(()=>ui.modify(source,...modifiers), /combined native paint admission/);
  }
  for (const modifiers of [[material,independent],[independent,material]]) {
    const combined = ui.modify(source,...modifiers);
    assert.deepEqual(combined.meta.overrides,{});
    assert.equal(combined.meta.gradientPaint[independentSlot].kind,'radial');
    assert.equal(combined.children,source.children);
  }
  assert.equal(source.meta.overrides,undefined);
  assert.equal(source.meta.gradientPaint,undefined);
}
assert.throws(()=>ui.modify(ui.text('label'),family.background()),TypeError);
for (const [props, conflicting, independent] of [
  [{startColor:'#FFFFFF'}, gradient.fill(linear), gradient.stroke(radial)],
  [{cTopLeft:'#FFFFFF'}, gradient.fill(linear), gradient.stroke(radial)],
  [{strokeStartColor:'#FFFFFF'}, gradient.stroke(radial), gradient.fill(linear)],
  [{strokeBottomLeftColor:'#FFFFFF'}, gradient.stroke(radial), gradient.fill(linear)],
]) {
  const source = ui.shape({props:{shape:'box',...props}});
  assert.throws(()=>ui.modify(source,conflicting), /Conflicting shape/);
  assert.ok(ui.modify(source,independent).meta.gradientPaint);
}
// Constructor defaults apply to options, not to an already compiled descriptor.
for (const key of ['angle','offset','spread','interpolation']) {
  assert.throws(()=>gradient.background({...linear,[key]:undefined}),TypeError);
}
assert.equal(gradient.linear([{color:'#FFFFFF'}],{angle:undefined}).angle,90);
for (const value of [Number.MIN_VALUE, -Number.MIN_VALUE, 1e-50]) {
  assert.throws(()=>gradient.linear([{color:'#FFFFFF',at:value}]),TypeError);
  assert.throws(()=>gradient.linear([{color:'#FFFFFF',at:{fraction:0,px:value}}]),TypeError);
  assert.throws(()=>gradient.linear([{color:'#FFFFFF'}],{offset:value}),TypeError);
}
assert.equal(gradient.linear([{color:'#FFFFFF',at:2**-149}]).stops[0].at,2**-149);
assert.equal(gradient.linear([{color:'#FFFFFF',at:-0}]).stops[0].at,0);
// A tracked read may wrap objects but must never substitute a scalar for an object
// (or a new object for a scalar) before descriptor validation.
const changedPosition = new Proxy({color:'#FFFFFF',at:{fraction:0,px:1}}, {
  get(target,key,receiver) {return key === 'at' ? .5 : Reflect.get(target,key,receiver);}
});
assert.throws(()=>gradient.linear([changedPosition]), /Inconsistent gradient stop field/);
const changedStop = new Proxy([0], {
  get(target,key,receiver) {return key === '0' ? {color:'#FFFFFF'} : Reflect.get(target,key,receiver);}
});
assert.throws(()=>gradient.linear(changedStop), /Inconsistent gradient stop/);
console.log('Native gradient and shape material authoring fixtures');
