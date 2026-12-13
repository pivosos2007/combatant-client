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
const option = {present: p => { renders++; return {children:[ui.text({text:String(p.item.id)}),
  ui.text({text:String(p.readOnly)})]}; }};
const items = [1, 1n, '1', 9007199254740993n].map(id => ({id,onClick:'pick:'+String(id)}));
const id='選😀:window';
for (const mode of ['single','multiple']) {
  const Eager=choice.define(id,mode,option), Window=choice.virtual(id,mode,option);
  const navigation=Window.navigation;
  eq(navigation.axis,'y');eq(navigation.focusTarget.path.length,1);
  eq(Object.isFrozen(navigation),true);eq(Object.isFrozen(navigation.focusTarget.path[0]),true);
  const calls=renders;
  eq(Window({key:'owner',items:[],selected:mode==='single'?null:[]}).children.length,0);
  eq(renders,calls);eq(Window.navigation,navigation);
  for (const disabled of [false,true]) for (const readOnly of [false,true]) for (const reducedMotion of [false,true]) {
    const selected=mode==='single'?1n:[1n,9007199254740993n,'offscreen'];
    const p={key:'owner',items,selected,disabled,readOnly,reducedMotion};
    const all=Eager(p), win=Window({...p,items:items.slice(1,3),style:{width:100,height:40}});
    eq(win.type,'scroll');eq(win.style.overflow,'scroll-y');eq(win.style.gap,0);eq(win.children.length,2);
    for (let i=0;i<2;i++) {
      const row=win.children[i],btn=row.children[0],ref=all.children[i+1];
      eq(row.key,collection.virtualKey(id,items[i+1].id));eq(row.props.interactive,false);eq(row.props.pointerEvents,'none');
      eq(btn.type,'button');eq(btn.props.stateValues,ref.props.stateValues);eq(btn.events,ref.events);eq(btn.children[0].props.text,ref.children[0].props.text);
      eq(navigation.focusTarget.path,[{key:btn.key,type:btn.type}]);
      eq(btn.props.stateValues.selected,i===0);eq(btn.props.disabled,disabled||readOnly);
      eq(btn.children[1].props.text,String(readOnly));eq(ref.children[1].props.text,String(readOnly));
    }
    const shifted=Window({...p,items:items.slice(2)});eq(shifted.children[0].key,win.children[1].key);
    const empty=Window({...p,items:[]});eq(empty.key,win.key);eq(empty.children.length,0);
    const returned=Window({...p,items:[items[1],items[0]]});
    eq(returned.children[0].key,win.children[0].key);
    eq(returned.children[0].children[0].props.stateValues.selected,true);
    eq(returned.children[1].children[0].props.stateValues.selected,false);
    eq(returned.children[0].children[0].events.click,win.children[0].children[0].events.click);
    const itemLocked=Window({...p,items:[{...items[1],disabled:true}]});
    eq(itemLocked.children[0].children[0].props.disabled,true);
    eq(itemLocked.children[0].children[0].children[1].props.text,String(readOnly));
  }
  const initial={key:'owner',items:[],selected:mode==='single'?'offscreen':['offscreen']};
  eq(Window(initial).children.length,0);
  bad(()=>Window({...initial,readOnly:null}));bad(()=>Eager({...initial,readOnly:1}));
  bad(()=>Eager({...initial,items,modifiers:[n=>({...n,children:[]})]}));
  bad(()=>Eager({...initial,items,modifiers:[n=>({...n,props:{...n.props,disabled:true}})]}));
  const styled=Eager({...initial,items,modifiers:[n=>({...n,style:{...n.style,width:120}})]});
  eq(styled.children.length,items.length);eq(styled.style.width,120);
  const visible={...initial,items};
  bad(()=>ui.modify(Window(visible),n=>{n.children[0].children.length=0;return n;}));
  bad(()=>ui.modify(Window(visible),n=>{const row=n.children[0];row.children[0]={...row.children[0]};return n;}));
  bad(()=>ui.modify(Window(visible),n=>{n.children[0].children[0].events.click='other';return n;}));
  bad(()=>ui.modify(Window(visible),n=>{n.children[0]={...n.children[0]};return n;}));
  eq(ui.modify(Window(visible),n=>({...n,style:{...n.style,width:120}})).style.width,120);
  eq(ui.modify(Window(visible),ui.styleModifier({width:120})).style.width,120);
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
    for(const row of list.children){const button=virtual?row.children[0]:row;eq(button.props.stateValues.selected,false);eq(button.props.disabled,disabled||readOnly);eq(button.children[1].props.text,String(readOnly));}
    const later=Select({...p,items:items.slice(1)});const body=later.children[1];const row=body.children[2];
    eq((virtual?row.children[0]:row).props.stateValues.selected,true);
    eq(body.children[0].key,list.children[1].key);
    if(reducedMotion)eq(trigger.props.stateMotions.focus.durationMs,0);
  }
  bad(()=>Select({...p,key:''}));bad(()=>Select({...p,selected:NaN}));bad(()=>Select({...p,open:1}));bad(()=>Select({...p,disabled:true,readOnly:null}));
  bad(()=>Select({...p,modifiers:[n=>({...n,children:[]})]}));
  if(virtual) {
    bad(()=>Select({...p,modifiers:[n=>{n.children[1].children[0].children[0].events.click='other';return n;}]}));
    bad(()=>Select({...p,modifiers:[n=>{n.children[1].children[0].children.length=0;return n;}]}));
    eq(Select({...p,modifiers:[n=>({...n,style:{...n.style,width:120}})]}).style.width,120);
  }
  if(combo)bad(()=>Select({...p,query:null}));
  let triggerSnapshot;
  const Guarded = factory.define('Guarded', {...common,...(virtual?{virtualId:id}:{}),
    presentTrigger: snapshot => {
      triggerSnapshot = snapshot;
      eq(Object.isFrozen(snapshot),true);
      bad(()=>{snapshot.selected = 1n;});
      bad(()=>{snapshot.items = [];});
      bad(()=>{snapshot.onToggle = 'foreign.toggle';});
      bad(()=>{snapshot.modifiers = [];});
      if (combo) {
        bad(()=>{snapshot.onFocus = 'foreign.focus';});
        bad(()=>{snapshot.query = 'foreign draft';});
        bad(()=>{snapshot.selectedText = 'foreign selection';});
      }
      return {children:String(snapshot.selected)};
    }, ...(combo?{presentQuery: snapshot => {
      eq(snapshot,triggerSnapshot);
      bad(()=>{snapshot.onFocus = 'foreign.focus';});
      eq(snapshot.selectedText,p.selectedText);
      return {children:snapshot.query};
    }}:{})});
  const guarded = Guarded(p);
  const header = guarded.children[0];
  eq(Object.isFrozen(p),false);
  eq((combo?header.children[1]:header).events.click,p.onToggle);
  if (combo) {
    eq(header.children[0].events.click,p.onFocus);
    eq(header.children[0].children[0].props.text,p.query);
  }
  eq(guarded.children[1].children.length,p.items.length);
  for (const row of guarded.children[1].children) {
    eq((virtual?row.children[0]:row).props.stateValues.selected,false);
  }
}
// Java UiCollectionKeys and UiScriptPacket both use BigInteger.bitLength() <= 4096.
const limit=1n<<4096n;
for(const key of [-limit,-1n,0n,limit-1n]) {
  eq(collection.isKey(key),true);
  eq(collection.virtualKey('wide',key),'@collection:virtual:4:wide:b:'+key);
}
for(const key of [limit,-limit-1n]) {
  eq(collection.isKey(key),false);
  bad(()=>collection.virtualKey('wide',key));
  const Wide=choice.virtual('wide','single',option);
  bad(()=>Wide({key:'w',items:[],selected:key}));
  bad(()=>Wide({key:'w',items:[{id:key,onClick:'pick'}],selected:null}));
}
console.log(`select/virtual choice checks: ${checks}`);
