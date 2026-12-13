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
globalThis.ui = ui; // Legacy SpectrumFoundation uses the provided authoring global.
const {collection} = await import(new URL('collection.js', api));
const {select, comboBox} = await import(new URL('select.js', api));
const {SpectrumPicker} = await import(new URL('kits/adobe/spectrum2/picker.js', api));
const {SpectrumComboBox} = await import(new URL('kits/adobe/spectrum2/combo-box.js', api));
let checks = 0;
const ok = (value, message) => { assert(value, message); checks++; };
const bad = f => { assert.throws(f, e => e instanceof TypeError || e instanceof RangeError); checks++; };
const all = n => [n, ...n.children.flatMap(all)];
const find = (n,k) => all(n).find(c => c.key === k);
const passive = n => { for(const child of all(n)) ok(child.props.interactive===false && child.props.pointerEvents==='none' && Object.keys(child.events).length===0,'decoration'); };
const items = [1,1n,'1',9007199254740993n].map(id=>({id,label:String(id),onClick:'choose:'+String(id)}));
const unvisited = new Proxy([], {get(){throw Error('Anchor must not iterate options');}});
for (const factory of [select,comboBox]) for (const virtual of [false,true]) {
  const combo = factory===comboBox, id = 'anchored-options:'+String(combo)+':'+String(virtual);
  let renders=0;
  const definition={presentTrigger: p=>({children:ui.text(String(p.selected))}),presentOption:p=>{
    renders++; return {children:ui.text(p.item.label)};
  }, ...(combo?{presentQuery:p=>({children:ui.text(p.query)})}:{}), ...(virtual?{virtualId:id}:{})};
  const Family=factory.defineAnchored('anchor:'+id,definition);
  const Inline=factory.define('inline:'+id,definition);
  const props={key:'anchor',items:unvisited,selected:1n,open:true,onToggle:'toggle',
    ...(combo?{onFocus:'focus',selectedText:'Committed',query:'Draft'}:{})};
  ok(Object.isFrozen(Family),'definition immutable');
  for(const open of [false,true])for(const disabled of [false,true])for(const readOnly of [false,true])for(const reducedMotion of [false,true]){
    const before=renders, p={...props,open,disabled,readOnly,reducedMotion};
    const anchor=Family.Anchor(p), again=Family.Anchor({...p,open:!open});
    ok(renders===before && anchor.children.length===1 && again.children.length===1,'detached anchor');
    ok(anchor.key===again.key,'anchor identity');
    const header=anchor.children[0], button=combo?header.children[1]:header;
    ok(button.events.click==='toggle'&&button.props.disabled===(disabled||readOnly),'toggle owner');
    ok(button.props.stateValues.selected===open,'committed open');
    if(combo){const query=header.children[0];ok(query.events.click==='focus'&&query.props.disabled===(disabled||readOnly),'independent query');ok(query.children[0].props.text==='Draft','host draft');ok(query.key!==button.key,'independent keys');}
    const surface=Family.Surface({key:'surface',items:items.slice(1,3),selected:1n,disabled,readOnly,reducedMotion,optionsStyle:{width:160,height:80}});
    ok(surface.type===(virtual?'scroll':'column')&&surface.children.length===2,'candidate surface');
    ok(renders===before+2,'only explicit surface renders');
    for(const [i,row] of surface.children.entries()){
      const option=virtual?row.children[0]:row;
      ok(option.props.stateValues.selected===(i===0)&&option.props.disabled===(disabled||readOnly),'selection and permissions');
      ok(option.events.click===items[i+1].onClick,'exact action reference');
      if(virtual){ok(row.key===collection.virtualKey(id,items[i+1].id),'native indexed key');ok(Family.navigation.focusTarget.path[0].key===option.key&&Family.navigation.focusTarget.path[0].type==='button','exact focus path');}
      if(reducedMotion)ok(option.props.stateMotions.hover.durationMs===0,'reduced motion');
    }
    const returned=Family.Surface({key:'surface',items:[items[2],items[1]],selected:9007199254740993n});
    ok(returned.key===surface.key&&returned.children[1].key===surface.children[0].key,'retained keys');
    ok(returned.children.every(r=>!(virtual?r.children[0]:r).props.stateValues.selected),'off-window selection');
    const inFlow=Inline({...p,items:items.slice(1,3)});
    ok(inFlow.children.length===(open?2:1),'existing inline contract');
    bad(()=>ui.modify(anchor,n=>({...n,children:[]})));
  }
  for(const patch of [{key:' '},{items:null},{selected:undefined},{readOnly:null},{items:[items[0],items[0]]},{open:true},{context:{}},{modifiers:[]}])bad(()=>Family.Surface({key:'s',items,selected:null,...patch}));
  ok(virtual?Family.navigation.axis==='y':!Object.hasOwn(Family,'navigation'),'metadata only for virtual');
  const opening=factory.opening(160,84,{gap:4,minAnchorWidth:true});
  ok(Object.isFrozen(opening)&&Object.keys(opening).length===13&&opening.mode==='non-modal'&&opening.width===160&&opening.height===84,'canonical portal declaration');
  bad(()=>factory.opening(0,84));bad(()=>factory.opening(160,84,{mode:'modal'}));
}
const state=select.anchorState({selected:1n,open:true,readOnly:true});
ok(Object.isFrozen(state)&&state.selected===1n&&state.open&&state.blocked,'detached state');
for(const p of [{selected:NaN,open:true},{selected:null,open:1},{selected:null,open:true,disabled:null}])bad(()=>select.anchorState(p));
for(const open of [false,true])for(const disabled of [false,true])for(const readOnly of [false,true])for(const reducedMotion of [false,true]){
  const blocked=disabled||readOnly;
  const picker=SpectrumPicker.render({key:'p',selected:1n,selectedText:'Owner label',items,open,disabled,readOnly,reducedMotion,onClick:'toggle'});
  const combo=SpectrumComboBox.render({key:'c',selected:1n,selectedText:'Owner label',query:'Draft',open,disabled,readOnly,reducedMotion,onOpen:'focus'});
  for(const [node,key,action] of [[picker,'p','toggle'],[combo,'c','focus']]){
    ok(node.key===key&&node.type==='button'&&node.props.disabled===blocked,'raw host key');
    ok(node.events.click===(blocked?undefined:action)&&node.props.stateValues.selected===open,'owner admission');
    for(const child of node.children)passive(child);
    if(reducedMotion)ok(node.props.stateMotions.hover.durationMs===0,'reduced motion');
    bad(()=>ui.modify(node,n=>({...n,events:{click:'other'}})));
  }
  ok(find(picker,'p:selected').props.text==='Owner label','selected label');
  ok(find(combo,'c:text').props.text===(open?'Draft':'Owner label'),'draft versus committed text');
  ok(!!find(combo,'c:caret')===(open&&!blocked),'legacy owner-sampled caret');
}
const offscreen=SpectrumPicker.render({key:'p',selected:9007199254740993n,selectedText:'Off-window',items:[],onClick:'toggle'});
ok(find(offscreen,'p:selected').props.text==='Off-window','offscreen label');
ok(find(SpectrumPicker.render({key:'p',value:'1',items,onClick:'toggle'}),'p:selected').props.text==='1','legacy string');
ok(find(SpectrumPicker.render({key:'p',items,placeholder:'Choose'}),'p:selected').props.text==='Choose','no inferred selection');
ok(SpectrumComboBox.render({open:true}).props.disabled===true,'missing action blocked');
bad(()=>SpectrumPicker.render({items:[items[0],items[0]]}));bad(()=>SpectrumComboBox.render({open:null}));
console.log(`anchored select authoring checks: ${checks}`);
