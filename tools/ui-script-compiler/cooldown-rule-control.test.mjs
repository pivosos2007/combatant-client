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
const { cooldownRuleControl } = await import(new URL('cooldown-rule-control.js', api));
const { slider } = await import(new URL('slider.js', api));
const { control } = await import(new URL('control.js', api));
const { ui } = await import(new URL('ui.js', api));
const id='minecraft:ender_pearl';
const rule=Object.freeze({id,enabled:true,seconds:30,uses:2,windowSeconds:5,scope:'pvp_grace',trigger:'consume_finish',blockMode:'none'});
const other=Object.freeze({...rule,id:'minecraft:chorus_fruit',seconds:45});
const rows=Object.freeze([other,rule]);
const state={available:true,writable:true,editing:false,bindingId:1,revision:0,acceptedThrough:0,editId:0,committed:rows,display:rows};
const wire=r=>[r.id,r.enabled,r.seconds,r.uses,r.windowSeconds,r.scope,r.trigger,r.blockMode];
const Slider=slider.define('RuleRange',{present:p=>({children:ui.text(String(p.value))})});
const Check=control.defineButton('RuleToggle','checkbox',{present:()=>({})});
const Radio=control.defineButton('RuleChoice','radio',{present:p=>({children:ui.text(p.label)})});
const begin={controlKey:'rule',bindingId:1,sequence:1,revision:0,editId:0,editing:false,writable:true,committed:rows,display:rows,
  event:{type:'dragBegin',action:'@mounted.1.settingEdit',button:0,localX:0,width:100}};
const update={...begin,sequence:2,editId:1,editing:true,event:{...begin.event,type:'dragUpdate',localX:50}};
const receipt={status:'DELIVERED',result:'PREVIEWED',bindingId:1,sequence:2,acceptedThrough:2,editId:0};
const end={...update,sequence:3,event:{...update.event,type:'dragEnd'},previousReceipt:receipt};
const absent={...state,committed:[other],display:[other]};
for(const [field,min,max,mid] of [['seconds',0,3600,1800],['uses',1,64,33],['windowSeconds',0,3600,1800]]) {
  let calls=0;
  const Bound=cooldownRuleControl.defineNumeric(id,field,1,c=>{
    calls++;assert.equal(Object.isFrozen(c),true);assert.equal(c.min,min);assert.equal(c.max,max);
    return Slider({key:'number',...c});
  });
  const mount=state=>Bound.render({key:'rule',state});
  assert.equal(mount(null).key,mount(absent).key);assert.equal(calls,0);
  const root=mount(state);assert.equal(root.events.click,'@mounted.1.settingEdit');assert.equal(root.props.disabled,false);
  assert.equal(mount({...state,writable:false}).props.disabled,true);
  assert.equal(mount({...state,editing:true,display:[other,{...rule,[field]:mid}]}).key,root.key);
  assert.deepEqual(Bound.edit(begin),['begin',1,1,0]);
  assert.deepEqual(Bound.edit(update),['preview',1,2,1,'cooldown-rules',[wire(other),wire({...rule,[field]:mid})]]);
  assert.deepEqual(Bound.edit({...update,committed:[rule,other],display:[rule,other]}),
    ['preview',1,2,1,'cooldown-rules',[wire({...rule,[field]:mid}),wire(other)]]);
  assert.deepEqual(Bound.edit({...update,event:{...update.event,width:0}}),['preview',1,2,1,'cooldown-rules',null]);
  assert.equal(Bound.edit({...begin,committed:[other],display:[other]}),null);
  assert.deepEqual(Bound.edit({...update,committed:[other],display:[other]}),['preview',1,2,1,'cooldown-rules',null]);
  assert.deepEqual(Bound.edit(end),['commit',1,3,1]);
  assert.deepEqual(Bound.edit({...end,committed:[other],display:[other]}),['cancel',1,3,1]);
  assert.deepEqual(Bound.edit({...end,previousReceipt:{status:'NO_COMMAND'}}),['cancel',1,3,1]);
  assert.equal(Bound.edit({...update,writable:false}),null);
  assert.throws(()=>Bound.render({key:'rule',state,children:'unsupported'}),TypeError);
  assert.throws(()=>mount({...state,display:[other,{...rule,[field]:max+1}]}),TypeError);
}
for(const [field,target,count] of [['enabled',false,1],['scope','always',3],['trigger','totem_pop',3],['blockMode','any',4]]) {
  const toggle=field==='enabled';
  const Bound=cooldownRuleControl.defineDiscrete(id,field,1,c=>{
    assert.equal(Object.isFrozen(c),true);
    return (toggle?Check:Radio)({key:c.key,selected:c.selected,disabled:c.disabled,onClick:c.onClick,label:String(c.choice)});
  });
  const mount=state=>Bound.render({key:'rule',state});
  const shell=mount(state);assert.equal(shell.children.length,count);
  assert.equal(shell.children.filter(c=>c.props.stateValues.selected).length,1);
  assert.equal(shell.props.interactive,false);
  assert.equal(mount(absent).children.length,0);
  assert.equal(mount(null).children.length,0);
  assert.ok(mount({...state,writable:false}).children.every(c=>c.props.disabled));
  assert.ok(mount({...state,editing:true}).children.every(c=>c.props.disabled));
  const intent=toggle?'toggle':target;
  const click={...begin,event:{type:'pointerClick',button:0,action:'@mounted.1.settingEdit:'+intent}};
  assert.deepEqual(Bound.edit(click),['apply',1,1,0,'cooldown-rules',[wire(other),wire({...rule,[field]:target})]]);
  assert.equal(Bound.edit({...click,event:{...click.event,action:'@mounted.1.settingEdit:foreign'}}),null);
  assert.equal(Bound.edit({...click,committed:[other],display:[other]}),null);
  assert.equal(Bound.edit({...click,writable:false}),null);
  assert.equal(Bound.edit({...click,editing:true,editId:1,sequence:2}),null);
  if(!toggle) assert.equal(Bound.edit({...click,event:{...click.event,action:'@mounted.1.settingEdit:'+rule[field]}}),null);
}
assert.throws(()=>cooldownRuleControl.defineNumeric(id,'enabled',1,()=>null),TypeError);
assert.throws(()=>cooldownRuleControl.defineDiscrete(id,'seconds',1,()=>null),TypeError);
assert.throws(()=>cooldownRuleControl.defineNumeric('', 'seconds',1,()=>null),TypeError);
assert.equal(rule.seconds,30);assert.equal(rule.enabled,true);

// Import the exact ESM consumer used by the native fixture, resolving only its resource paths.
const fixture = readFileSync(new URL('../../src/test/resources/assets/combatant/ui/test/mounted-composite-catalog.js', import.meta.url), 'utf8')
  .replace(/from '\.\.\/api\/([^']+)'/g, (_, file) => `from '${new URL(file, api).href}'`);
const { settingEdit } = await import('data:text/javascript;base64,' + Buffer.from(fixture).toString('base64'));
assert.deepEqual(settingEdit({props:{...update,controlKey:'ruleSeconds'}}),
  ['preview',1,2,1,'cooldown-rules',[wire(other),wire({...rule,seconds:1800})]]);
assert.deepEqual(settingEdit({props:{...begin,controlKey:'ruleEnabled',event:{type:'activate',action:'@mounted.1.settingEdit:toggle'}}}),
  ['apply',1,1,0,'cooldown-rules',[wire(other),wire({...rule,enabled:false})]]);
assert.deepEqual(settingEdit({props:{...begin,controlKey:'ruleScope',event:{type:'activate',action:'@mounted.1.settingEdit:always'}}}),
  ['apply',1,1,0,'cooldown-rules',[wire(other),wire({...rule,scope:'always'})]]);
