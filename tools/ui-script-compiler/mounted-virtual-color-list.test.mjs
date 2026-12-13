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
const { collection } = await import(new URL('collection.js', api));
// Native module resource imports resolve ../api through the resource namespace. In Node,
// load the same fixture source with only the resource import prefix mapped to the API URL.
const source = readFileSync(new URL('../../src/test/resources/assets/combatant/ui/test/mounted-virtual-color-list.js', import.meta.url), 'utf8');
const { render, settingEdit } = await import('data:text/javascript;base64,' + Buffer.from(
  source.replaceAll("from '../api/", "from '" + api.href)).toString('base64'));
const access = {available:true, writable:true, editing:false};
const redacted = {available:false, writable:false, editing:false};
const fallback = {argb:0x7f102030, rainbow:true};
const explicit = {argb:-1, rainbow:false};
const entries = ['minecraft:stone','minecraft:dirt','minecraft:sand','minecraft:glass']
  .map((id,i)=>Object.freeze({id,override:i===1?explicit:null}));
const row = (entry, index, expanded=false) => ({key:entry.id,data:{entry,expanded,policy:{
  canRemove:true,canMoveEarlier:index>0,canMoveLater:index+1<entries.length}}});
const windowOf = (rows, extra={})=>render({props:{access,rows,fallback,selectedId:entries[2].id,...extra}});
const scroll = root=>root.children[0].children[0];
const body = wrapper=>wrapper.children[0];
const byKey = (node,key) => {
  if (node.key === key) return node;
  for (const child of node.children ?? []) { const match=byKey(child,key); if(match) return match; }
};
const button = (wrapper, op)=>body(wrapper).children.find(n=>n.events?.click?.includes(`:${op}:`));
const text = (wrapper,key)=>byKey(wrapper,key).props.text;
const bootstrap = render({props:{}});
const only = windowOf([row(entries[2],2,true)]);
const first = scroll(only).children[0];
assert.equal(scroll(bootstrap).key,scroll(only).key);
assert.equal(scroll(bootstrap).children.length,0);
assert.equal(first.key,collection.virtualKey('mounted-color-list',entries[2].id));
assert.equal(button(first,'earlier').props.disabled,false);
assert.equal(button(first,'later').props.disabled,false);
assert.equal(text(first,'selection'),'true');
assert.equal(text(first,'inheritance'),'true');
assert.equal(text(first,'color'),'#7F102030');
assert.equal(text(first,'expanded'),'true');
const overlap = scroll(windowOf([row(entries[1],1),row(entries[2],2,true)])).children;
assert.equal(overlap[1].key,first.key);
assert.equal(button(overlap[1],'earlier').key,button(first,'earlier').key);
assert.equal(text(overlap[0],'inheritance'),'false');
assert.equal(text(overlap[0],'color'),'#FFFFFFFF');
assert.equal(text(overlap[0],'selection'),'false');
assert.equal(byKey(overlap[0],'expanded'),undefined);
const newFallback = {argb:0x00112233,rainbow:false};
const changed = scroll(windowOf([row(entries[2],2,true),row(entries[1],1)],{fallback:newFallback})).children;
assert.equal(text(changed[0],'color'),'#00112233');
assert.equal(text(changed[1],'color'),'#FFFFFFFF');
assert.equal(changed[0].key,first.key);
assert.equal(entries[2].override,null);
assert.equal(text(scroll(windowOf([row(entries[2],2,true)])).children[0],'selection'),'true');
assert.equal(button(scroll(windowOf([row(entries[0],0)])).children[0],'earlier').props.disabled,true);
for (const flags of [{...access,writable:false},{...access,editing:true}]) {
  const item=scroll(windowOf([row(entries[2],2)],{access:flags})).children[0];
  for (const op of ['remove','earlier','later']) assert.equal(button(item,op).props.disabled,true);
}
assert.equal(scroll(windowOf([],{access:redacted})).key,scroll(bootstrap).key);
assert.throws(()=>windowOf([row(entries[0],0)],{access:redacted}),TypeError);
assert.throws(()=>windowOf([{...row(entries[0],0),key:entries[1].id}]),TypeError);
assert.throws(()=>windowOf([row(entries[0],0),row(entries[0],0)]),TypeError);

// Route the actual rendered button using a fresh full model, including off-window rows.
// A callback's current order, not the old projected row index, determines the move.
const exact=9007199254740993n;
const snapshot = order=>({entries:order,fallback,supportsAlpha:true,listRevision:exact,fallbackRevision:exact+1n});
const click = (order,action,extra={})=>{
  const state=snapshot(order);
  return {controlKey:'virtualColors',bindingId:exact,sequence:exact+1n,revision:exact+2n,
    editId:0,editing:false,writable:true,committed:state,display:state,event:{type:'activate',action},...extra};
};
const earlier=button(first,'earlier').events.click;
const wireEntry=entry=>[entry.id,entry.override===null?null:[entry.override.argb,entry.override.rainbow]];
const fresh=[entries[0],entries[2],entries[3],entries[1]];
assert.deepEqual(settingEdit({props:click(fresh,earlier)}),
  ['apply',exact,exact+1n,exact+2n,'color-list',[entries[2],entries[0],entries[3],entries[1]].map(wireEntry)]);
assert.equal(settingEdit({props:click([entries[2],entries[0]],earlier)}),null);
assert.equal(settingEdit({props:click([entries[0],entries[1]],earlier)}),null);
assert.equal(settingEdit({props:click(fresh,earlier,{writable:false})}),null);
assert.equal(settingEdit({props:click(fresh,earlier,{controlKey:'other'})}),null);
assert.deepEqual(settingEdit({props:click(fresh,button(first,'remove').events.click)})[5],
  [entries[0],entries[3],entries[1]].map(wireEntry));
console.log('mounted virtual color-list fixture contract passed');
