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
const { settingControl } = await import(new URL('setting-control.js', api));
// Import the real mounted fixture; its resource-loader-relative API paths need file URLs in Node.
const fixture = readFileSync(new URL('../../src/test/resources/assets/combatant/ui/test/mounted-composite-catalog.js', import.meta.url), 'utf8')
  .replace(/from '\.\.\/api\/([^']+)'/g, (_, file) => `from '${new URL(file, api).href}'`);
const { settingEdit } = await import('data:text/javascript;base64,' + Buffer.from(fixture).toString('base64'));
const id = 'minecraft:stone';
const neighbor = Object.freeze({id:'minecraft:dirt',override:Object.freeze({argb:-1,rainbow:false})});
const fallback = Object.freeze({argb:0x807f2040|0,rainbow:true});
const inherited = Object.freeze({id,override:null});
const original = Object.freeze({entries:Object.freeze([inherited,neighbor]),fallback,supportsAlpha:true,
  listRevision:0,fallbackRevision:9007199254740993n});
const changedFallback = {...original,fallback:{argb:0x40112233,rainbow:false},fallbackRevision:9007199254740994n};
const explicit = {...original,entries:[{id,override:{argb:0x40123456,rainbow:false}},neighbor]};
const explicitWhite = {...original,entries:[{id,override:{argb:-1,rainbow:false}},neighbor]};
const absent = {...original,entries:[neighbor]};
const opaque = {...original,supportsAlpha:false,fallback:{argb:-1,rainbow:false}};
const state = {available:true,writable:true,editing:false,bindingId:1,revision:0,acceptedThrough:0,editId:0,
  committed:original,display:original};
let calls = 0;
const Color = colorControl.define('ListEntry', {present: (p,projection) => {
  calls++;
  return {children:[ui.text(projection.hex),ui.text(String(p.inherited)),ui.text(p.entryId),ui.text(String(p.rainbow))]};
}});
for (const channel of ['alpha','hue','area']) {
  const Channel = settingControl.defineColorListEntryChannel(id,channel,1,{},(_p,_s,c)=>Color({key:'channel',...c}));
  const mount = (snapshot,hueHint=120) => Channel({key:'entryColor',state:snapshot,hueHint});
  const view = value => ({...state,committed:value,display:value});
  const before = calls;
  const bootstrap = mount(null);
  assert.equal(mount(view(absent)).key,bootstrap.key);
  assert.equal(mount({available:false,writable:false,editing:false}).key,bootstrap.key);
  assert.equal(calls,before);
  const node = mount(state);
  assert.equal(node.events.click,'@mounted.1.settingEdit');
  assert.equal(node.props.disabled,false);
  assert.deepEqual(node.children.map(child=>child.props.text),['#807F2040','true',id,'true']);
  for(const child of node.children) assert.equal(child.props.interactive,false);
  assert.equal(mount(view(changedFallback)).key,node.key);
  assert.deepEqual(mount(view(changedFallback)).children.map(child=>child.props.text),['#40112233','true',id,'false']);
  assert.deepEqual(mount(view(explicit)).children.map(child=>child.props.text),['#40123456','false',id,'false']);
  assert.deepEqual(mount(view({...explicit,fallback:changedFallback.fallback})).children.map(child=>child.props.text),
    ['#40123456','false',id,'false']);
  assert.deepEqual(mount(view(explicitWhite)).children.map(child=>child.props.text),['#FFFFFFFF','false',id,'false']);
  const draft = mount({...state,editing:true,editId:1,acceptedThrough:1,display:explicit});
  assert.equal(draft.key,node.key);
  assert.equal(draft.props.disabled,false);
  assert.equal(draft.children[1].props.text,'false');
  assert.equal(mount({...state,writable:false}).props.disabled,true);
  assert.equal(mount(view(opaque)).props.disabled,channel==='alpha');
  assert.throws(()=>mount(state,NaN),TypeError);
  assert.throws(()=>mount(view({...original,entries:[{id},neighbor]})),TypeError);
  assert.throws(()=>mount(view({...opaque,entries:explicit.entries})),TypeError);
  assert.throws(()=>ui.modify(mount(state),n=>({...n,events:{click:'foreign'}})),TypeError);
  for(const key of ['state','entryId','inherited','channel','hueHint','supportsAlpha','rainbow','value','editing','disabled','readOnly','onClick']) {
    assert.throws(()=>settingControl.defineColorListEntryChannel(id,channel,1,{[key]:undefined},()=>null),TypeError);
  }
}
for(const bad of ['', ' ', null, 'x'.repeat(257)]) assert.throws(()=>settingControl.defineColorListEntryChannel(bad,'alpha',1,{},()=>null),TypeError);
assert.throws(()=>settingControl.defineColorListEntryChannel(id,'rgb',1,{},()=>null),TypeError);
const event = (type,localX=25,width=100,action='@mounted.1.settingEdit')=>({type,action,button:0,localX,width,localY:20,height:100});
const bindingId=9007199254740993n, editId=bindingId+1n;
const begin = {controlKey:'entryColor',bindingId,sequence:editId,revision:0,editId:0,editing:false,writable:true,
  committed:original,display:original,event:event('dragBegin')};
const update = {...begin,editing:true,editId,sequence:editId+1n,event:event('dragUpdate')};
const edit = props => settingEdit({props});
const preview = payload => ['preview',bindingId,editId+1n,editId,'color-list',payload];
assert.deepEqual(edit(begin),['begin',bindingId,editId,0]);
assert.deepEqual(edit(update),preview([[id,[0x407f2040,true]],[neighbor.id,[-1,false]]]));
assert.deepEqual(edit({...update,event:event('dragUpdate',128,255)}),preview([[id,null],[neighbor.id,[-1,false]]]));
assert.deepEqual(edit({...update,committed:changedFallback,display:changedFallback}),
  preview([[id,null],[neighbor.id,[-1,false]]]));
assert.deepEqual(edit({...update,committed:explicit,display:explicit}),preview([[id,[0x40123456,false]],[neighbor.id,[-1,false]]]));
assert.deepEqual(edit({...update,committed:absent,display:absent}),preview(null));
assert.deepEqual(edit({...update,committed:opaque,display:opaque}),preview(null));
assert.deepEqual(edit({...update,event:event('dragUpdate',25,0)}),preview(null));
assert.equal(edit({...update,writable:false}),null);
const release = {...update,sequence:editId+2n,display:explicit,event:event('dragEnd')};
const previousReceipt = {status:'DELIVERED',result:'PREVIEWED',bindingId,sequence:editId+1n,acceptedThrough:editId+1n,editId:0};
assert.deepEqual(edit({...release,previousReceipt}),['commit',bindingId,editId+2n,editId]);
assert.deepEqual(edit({...release,previousReceipt:{status:'NO_COMMAND'}}),['cancel',bindingId,editId+2n,editId]);
const reset = {...begin,controlKey:'entryInherit',committed:explicit,display:explicit,event:event('pointerClick',0,100,'@mounted.1.settingEdit:inherit')};
assert.deepEqual(edit(reset),['apply',bindingId,editId,0,'color-list',[[id,null],[neighbor.id,[-1,false]]]]);
assert.equal(edit({...reset,committed:original,display:original}),null);
assert.equal(edit({...reset,committed:absent,display:absent}),null);
assert.equal(edit({...reset,writable:false}),null);
assert.equal(edit({...reset,event:event('pointerClick',0,100,'@mounted.1.settingEdit:foreign')}),null);
assert.equal(original.entries[0].override,null);
assert.equal(original.fallback,fallback);
