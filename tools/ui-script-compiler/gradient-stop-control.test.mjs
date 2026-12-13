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
const { settings } = await import(new URL('settings.js', api));
const { settingControl } = await import(new URL('setting-control.js', api));
const { range } = await import(new URL('range.js', api));
const selected = 'middle';
const stops = [
  {id:'start',position:0,argb:-1,rainbow:false},
  {id:selected,position:0.25,argb:-2,rainbow:true},
  {id:'edge',position:0.25,argb:-3,rainbow:false},
  {id:'end',position:1,argb:-4,rainbow:false},
];
const original = {enabled:true,angleDegrees:90,maxStops:8,supportsAlpha:true,supportsRainbow:true,stops};
const state = {available:true,writable:true,editing:false,bindingId:1,revision:0,acceptedThrough:0,
  editId:0,committed:original,display:original};
let calls = 0;
const Slider = slider.define('GradientPosition', {present: p => {
  calls++;
  return {children:[ui.text(String(p.value)),ui.text(p.stopId),ui.text(String(p.rainbow))]};
}});
const Position = settingControl.defineGradientStopPosition(selected,1,{},(_p,_s,c)=>Slider({key:'position',...c}));
const mount = value => Position({key:'gradient',state:value});
const bootstrap = mount(null);
const absent = {...original,stops:stops.filter(s=>s.id!==selected)};
assert.equal(mount({...state,committed:absent,display:absent}).key,bootstrap.key);
assert.equal(mount({available:false,writable:false,editing:false}).key,bootstrap.key);
assert.equal(calls,0);
const node = mount(state);
assert.equal(node.events.click,'@mounted.1.settingEdit');
assert.equal(node.props.disabled,false);
assert.equal(node.children[0].props.text,'0.25');
assert.equal(node.children[1].props.text,selected);
assert.equal(node.children[2].props.text,'true');
for(const child of node.children) assert.equal(child.props.interactive,false);
const moved = {...original,stops:[stops[0],stops[2],{...stops[1],position:0.75},stops[3]]};
const draft = mount({...state,editing:true,editId:1,acceptedThrough:1,display:moved});
assert.equal(draft.key,node.key);
assert.equal(draft.props.disabled,false);
assert.equal(draft.children[0].props.text,'0.75');
assert.equal(mount({...state,writable:false}).props.disabled,true);
assert.throws(()=>ui.modify(mount(state),n=>({...n,events:{click:'foreign'}})),TypeError);
for(const bad of ['',' ',null,'x'.repeat(65)]) assert.throws(()=>settingControl.defineGradientStopPosition(bad,1,{},()=>null),TypeError);
for(const key of ['state','stopId','min','max','value','argb','rainbow','editing','disabled','readOnly','onClick']) {
  assert.throws(()=>settingControl.defineGradientStopPosition(selected,1,{[key]:undefined},()=>null),TypeError);
}
const event = (type,localX=75,width=100)=>({type,action:'@mounted.1.settingEdit',button:0,localX,width});
const bindingId=9007199254740993n, editId=bindingId+1n;
const callback = {bindingId,sequence:editId,revision:0,editId:0,editing:false,writable:true,
  committed:original,display:original,event:event('dragBegin')};
const drag = props => settingControl.dragComposite(props,'gradient',p=>{
  const position=range.pointerFraction(p.event);
  return position===null?null:settings.gradientProposal(p.committed,{type:'move',id:selected,position});
});
assert.deepEqual(drag(callback),['begin',bindingId,editId,0]);
const update = {...callback,editing:true,editId,sequence:editId+1n,event:event('dragUpdate')};
const wire = [true,90,[['start',0,-1,false],['edge',0.25,-3,false],[selected,0.75,-2,true],['end',1,-4,false]]];
assert.deepEqual(drag(update),['preview',bindingId,editId+1n,editId,'gradient',wire]);
assert.deepEqual(drag({...update,committed:absent,display:absent}),['preview',bindingId,editId+1n,editId,'gradient',null]);
assert.deepEqual(drag({...update,event:event('dragUpdate',75,0)}),['preview',bindingId,editId+1n,editId,'gradient',null]);
const release = {...update,sequence:editId+2n,display:moved,event:event('dragEnd')};
const previousReceipt = {status:'DELIVERED',result:'PREVIEWED',bindingId,sequence:editId+1n,acceptedThrough:editId+1n,editId:0};
assert.deepEqual(drag({...release,previousReceipt}),['commit',bindingId,editId+2n,editId]);
assert.deepEqual(drag({...release,previousReceipt:{status:'NO_COMMAND'}}),['cancel',bindingId,editId+2n,editId]);
assert.equal(drag({...update,writable:false}),null);
assert.equal(original.stops[1].position,0.25);
