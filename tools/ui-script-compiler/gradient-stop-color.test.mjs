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
const { colorControl } = await import(new URL('color-control.js', api));
const { settings } = await import(new URL('settings.js', api));
const { settingControl } = await import(new URL('setting-control.js', api));
const selected = 'middle';
const stops = Object.freeze([
  Object.freeze({id:'start',position:0,argb:-1,rainbow:false}),
  Object.freeze({id:selected,position:0.25,argb:0x807f2040|0,rainbow:true}),
  Object.freeze({id:'edge',position:0.25,argb:-3,rainbow:false}),
  Object.freeze({id:'end',position:1,argb:-4,rainbow:false}),
]);
const original = Object.freeze({enabled:true,angleDegrees:90,maxStops:8,supportsAlpha:true,supportsRainbow:true,stops});
const state = {available:true,writable:true,editing:false,bindingId:1,revision:0,acceptedThrough:0,
  editId:0,committed:original,display:original};
const absent = {...original,stops:stops.filter(s=>s.id!==selected)};
const opaque = {...original,supportsAlpha:false,stops:stops.map(s=>({...s,argb:s.argb|0xff000000}))};
const noRainbow = {...original,supportsRainbow:false};
let calls = 0;
const Color = colorControl.define('StopColor', {present: (p,projection) => {
  calls++;
  return {children:[ui.text(projection.hex),ui.text(p.stopId),ui.text(p.channel),ui.text(String(p.rainbow))]};
}});
const channels = ['alpha','hue','area'];
for(const channel of channels) {
  const Channel = settingControl.defineGradientStopColorChannel(selected,channel,1,{},(_p,_s,c)=>Color({key:'channel',...c}));
  const mount = (value,hueHint=120) => Channel({key:'gradientColor',state:value,hueHint});
  const before = calls;
  const bootstrap = mount(null);
  assert.equal(mount({...state,committed:absent,display:absent}).key,bootstrap.key);
  assert.equal(mount({available:false,writable:false,editing:false}).key,bootstrap.key);
  assert.equal(calls,before);
  const node = mount(state);
  assert.equal(node.events.click,'@mounted.1.settingEdit');
  assert.equal(node.props.disabled,false);
  assert.equal(node.children[0].props.text,'#807F2040');
  assert.equal(node.children[1].props.text,selected);
  assert.equal(node.children[2].props.text,channel);
  assert.equal(node.children[3].props.text,'true');
  for(const child of node.children) assert.equal(child.props.interactive,false);
  const changed = {...original,stops:stops.map(s=>s.id===selected?{...s,argb:0x407f2040}:s)};
  const draft = mount({...state,editing:true,editId:1,acceptedThrough:1,display:changed});
  assert.equal(draft.key,node.key);
  assert.equal(draft.props.disabled,false);
  assert.equal(draft.children[0].props.text,'#407F2040');
  assert.equal(mount({...state,writable:false}).props.disabled,true);
  assert.equal(mount({...state,committed:opaque,display:opaque}).props.disabled,channel==='alpha');
  assert.throws(()=>mount({...state,committed:noRainbow,display:noRainbow}),TypeError);
  assert.throws(()=>mount(state,NaN),TypeError);
  assert.throws(()=>ui.modify(mount(state),n=>({...n,events:{click:'foreign'}})),TypeError);
  for(const key of ['state','stopId','channel','hueHint','supportsAlpha','rainbow','value','editing','disabled','readOnly','onClick']) {
    assert.throws(()=>settingControl.defineGradientStopColorChannel(selected,channel,1,{[key]:undefined},()=>null),TypeError);
  }
}
for(const bad of ['',' ',null,'x'.repeat(65)]) assert.throws(()=>settingControl.defineGradientStopColorChannel(bad,'alpha',1,{},()=>null),TypeError);
assert.throws(()=>settingControl.defineGradientStopColorChannel(selected,'rgb',1,{},()=>null),TypeError);
const event = type=>({type,action:'@mounted.1.settingEdit',button:0,localX:25,width:100,localY:20,height:100});
const bindingId=9007199254740993n, editId=bindingId+1n;
const callback = {bindingId,sequence:editId,revision:0,editId:0,editing:false,writable:true,
  committed:original,display:original,event:event('dragBegin')};
const update = {...callback,editing:true,editId,sequence:editId+1n,event:event('dragUpdate')};
for(const channel of channels) {
  const drag = props=>settingControl.dragComposite(props,'gradient',p=>{
    const stop=p.committed.stops.find(s=>s.id===selected);
    if(stop===undefined)return null;
    const proposal=colorControl.pointerProposal({argb:stop.argb,rainbow:stop.rainbow,supportsAlpha:p.committed.supportsAlpha},channel,120,p.event);
    return proposal===null?null:settings.gradientProposal(p.committed,{type:'recolor',id:selected,color:proposal});
  });
  assert.deepEqual(drag(callback),['begin',bindingId,editId,0]);
  const preview=drag(update);
  assert.deepEqual(preview.slice(0,5),['preview',bindingId,editId+1n,editId,'gradient']);
  const [enabled,angle,rows]=preview[5];
  assert.equal(enabled,true); assert.equal(angle,90);
  assert.deepEqual(rows.map(row=>row[0]),stops.map(s=>s.id));
  assert.deepEqual(rows.map(row=>row[1]),stops.map(s=>s.position));
  for(const index of [0,2,3]) assert.deepEqual(rows[index],[stops[index].id,stops[index].position,stops[index].argb,stops[index].rainbow]);
  assert.equal(rows[1][3],true);
  if(channel==='alpha') assert.equal(rows[1][2],0x407f2040);
  else assert.equal(rows[1][2]>>>24,0x80);
  assert.deepEqual(drag({...update,committed:absent,display:absent}),['preview',bindingId,editId+1n,editId,'gradient',null]);
  assert.equal(drag({...update,writable:false}),null);
  if(channel==='alpha') assert.deepEqual(drag({...update,committed:opaque,display:opaque}),['preview',bindingId,editId+1n,editId,'gradient',null]);
  const draft={...original,stops:rows.map(([id,position,argb,rainbow])=>({id,position,argb,rainbow}))};
  const release={...update,sequence:editId+2n,display:draft,event:event('dragEnd')};
  const previousReceipt={status:'DELIVERED',result:'PREVIEWED',bindingId,sequence:editId+1n,acceptedThrough:editId+1n,editId:0};
  assert.deepEqual(drag({...release,previousReceipt}),['commit',bindingId,editId+2n,editId]);
  assert.deepEqual(drag({...release,previousReceipt:{status:'NO_COMMAND'}}),['cancel',bindingId,editId+2n,editId]);
}
assert.equal(original.stops[1].argb,0x807f2040|0);
