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
const {ui} = await import(new URL('ui.js', api));
const {collection} = await import(new URL('collection.js', api));
const {choice} = await import(new URL('choice.js', api));
const {select, comboBox} = await import(new URL('select.js', api));
let checks = 0, renders = 0;
const eq = (a,b) => { assert.deepEqual(a,b); checks++; };
const bad = f => { assert.throws(f, TypeError); checks++; };
const option = {present: p => { renders++; return {children:ui.text({text:String(p.item.id)})}; }};
const items = [1, 1n, '1', 9007199254740993n].map(id => ({id,onClick:'pick:'+String(id)}));
const id='選😀:window';
for (const mode of ['single','multiple']) {
  const Eager=choice.define(id,mode,option), Window=choice.virtual(id,mode,option);
  for (const disabled of [false,true]) for (const reducedMotion of [false,true]) {
    const selected=mode==='single'?1n:[1n,9007199254740993n,'offscreen'];
    const p={key:'owner',items,selected,disabled,reducedMotion};
    const all=Eager(p), win=Window({...p,items:items.slice(1,3),style:{width:100,height:40}});
    eq(win.type,'scroll');eq(win.style.overflow,'scroll-y');eq(win.style.gap,0);eq(win.children.length,2);
    for (let i=0;i<2;i++) {
      const row=win.children[i],btn=row.children[0],ref=all.children[i+1];
      eq(row.key,collection.virtualKey(id,items[i+1].id));eq(row.props.interactive,false);eq(row.props.pointerEvents,'none');
      eq(btn.type,'button');eq(btn.props.stateValues,ref.props.stateValues);eq(btn.events,ref.events);eq(btn.children[0].props.text,ref.children[0].props.text);
      eq(btn.props.stateValues.selected,i===0);eq(btn.props.disabled,disabled);
    }
    const shifted=Window({...p,items:items.slice(2)});eq(shifted.children[0].key,win.children[1].key);
  }
  const initial={key:'owner',items:[],selected:mode==='single'?'offscreen':['offscreen']};
  eq(Window(initial).children.length,0);
  bad(()=>Window({...initial,context:{}}));bad(()=>Window({...initial,items:[items[0],items[0]]}));
  bad(()=>Window({...initial,items:new Set(items)}));bad(()=>Window({...initial,selected:undefined}));
  bad(()=>Window({...initial,items:[{...items[0],disabled:1}]}));
  if(mode==='multiple')bad(()=>Window({...initial,selected:[1,1]}));
}
const common={presentTrigger:p=>({children:String(p.selected)}),presentOption:option.present};
for(const virtual of [false,true]) for(const combo of [false,true]) {
  const factory=combo?comboBox:select;
  const Select=factory.define('Picker',{...common,...(virtual?{virtualId:id}:{}),
    ...(combo?{presentQuery:p=>({children:p.query})}:{})});
  const p={key:'field',selected:9007199254740993n,open:true,items:items.slice(0,2),onToggle:'@mounted.1.toggle',
    optionsStyle:{height:40,width:100},...(combo?{onFocus:'@mounted.1.focus',query:'1e-',selectedText:'offscreen'}:{})};
  const before=renders;
  const closed=Select({...p,open:false,items:new Proxy([],{get(){throw Error('closed list iterated');}})});
  eq(renders,before);eq(closed.children.length,1);
  for(const disabled of [false,true])for(const readOnly of [false,true])for(const reducedMotion of [false,true]) {
    const node=Select({...p,disabled,readOnly,reducedMotion});
    const header=node.children[0],trigger=combo?header.children[1]:header,list=node.children[1];
    eq(node.type,'column');eq(node.key,closed.key);eq(node.props.interactive,false);eq(trigger.events.click,p.onToggle);
    eq(trigger.props.disabled,disabled||readOnly);eq(trigger.props.stateValues.selected,true);
    eq(trigger.key,(combo?closed.children[0].children[1]:closed.children[0]).key);
    if(combo){const query=header.children[0];eq(query.events.click,p.onFocus);eq(query.props.disabled,disabled||readOnly);eq(query.children[0].props.text,p.query);}
    eq(list.type,virtual?'scroll':'column');eq(list.children.length,2);
    for(const row of list.children){const button=virtual?row.children[0]:row;eq(button.props.stateValues.selected,false);eq(button.props.disabled,disabled||readOnly);}
    const later=Select({...p,items:items.slice(1)});const body=later.children[1];const row=body.children[2];
    eq((virtual?row.children[0]:row).props.stateValues.selected,true);
    eq(body.children[0].key,list.children[1].key);
    if(reducedMotion)eq(trigger.props.stateMotions.focus.durationMs,0);
  }
  bad(()=>Select({...p,key:''}));bad(()=>Select({...p,selected:NaN}));bad(()=>Select({...p,open:1}));bad(()=>Select({...p,disabled:true,readOnly:null}));
  bad(()=>Select({...p,modifiers:[n=>({...n,children:[]})]}));
  if(combo)bad(()=>Select({...p,query:null}));
}
console.log(`select/virtual choice checks: ${checks}`);
