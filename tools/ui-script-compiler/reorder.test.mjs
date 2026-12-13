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
const {reorder} = await import(new URL('reorder.js', api));
let checks = 0, renders = 0;
const eq = (a,b) => { assert.deepEqual(a,b); checks++; };
const bad = f => { assert.throws(f, e => e instanceof TypeError || e instanceof RangeError); checks++; };
const data = Object.freeze({prefix:'v='});
const def = {presentItem:(item,ctx)=>{renders++;return ui.text({text:ctx.prefix+String(item.id)});},
  presentMove:p=>({children:p.context.prefix+p.direction})};
const id='reorder:界😀', items=Object.freeze([1,1n,'1',9007199254740993n].map((id,i)=>Object.freeze({id,
  disabled:i===2,canMoveEarlier:i>0,canMoveLater:i<3,onMoveEarlier:'@mounted.1.earlier:7',onMoveLater:'@mounted.1.later:7'})));
for(const virtual of [false,true]) {
  const List=(virtual?reorder.virtual:reorder.define)(id,def);
  const props={key:'owner',items:virtual?items.slice(1,3):items,context:data,style:{width:100,height:40}};
  const original=List(props), row=(root,j)=>virtual?root.children[j].children[0]:root.children[j];
  for(const disabled of [false,true])for(const readOnly of [false,true])for(const reducedMotion of [false,true]) {
    const before=renders, node=List({...props,disabled,readOnly,reducedMotion});
    eq(renders-before,props.items.length);eq(node.type,virtual?'scroll':'column');
    eq(node.children.length,props.items.length);eq(node.key,original.key);
    for(let j=0;j<props.items.length;j++) {
      const item=props.items[j],r=row(node,j),[body,earlier,later]=r.children;
      eq(r.type,'row');eq(r.key,row(original,j).key);eq(r.props.interactive,false);eq(r.props.pointerEvents,'none');
      eq(body.props.text,data.prefix+String(item.id));eq(body.props.interactive,false);eq(body.props.pointerEvents,'none');
      if(virtual){eq(node.children[j].key,collection.virtualKey(id,item.id));eq(node.children[j].props.pointerEvents,'none');}
      for(const [button,action,can,direction] of [[earlier,item.onMoveEarlier,item.canMoveEarlier,'earlier'],[later,item.onMoveLater,item.canMoveLater,'later']]) {
        eq(button.events.click,action);eq(button.type,'button');eq(button.props.disabled,disabled||readOnly||item.disabled||!can);
        eq(button.props.stateValues.disabled,button.props.disabled);eq(button.children[0].props.text,data.prefix+direction);
        eq(button.children[0].props.pointerEvents,'none');eq(button.props.interactive,true);
        if(reducedMotion)for(const signal of ['hover','press','focus','focusVisible','disabled'])eq(button.props.stateMotions[signal].durationMs,0);
      }
    }
    const reversed=List({...props,items:props.items.slice().reverse()});
    for(let j=0;j<props.items.length;j++) {
      const r=row(reversed,props.items.length-1-j),o=row(original,j);
      eq(r.key,o.key);eq(r.children[1].key,o.children[1].key);eq(r.children[2].key,o.children[2].key);
    }
  }
  if(virtual) {
    eq(row(original,0).children[1].props.disabled,false); // First visible row may move earlier in full source.
    eq(original.style.overflow,'scroll-y');eq(original.style.gap,0);eq(List({...props,items:[]}).children.length,0);
    bad(()=>List({...props,items:Array(8193).fill(items[0])}));
    eq(List({...props,style:{overflow:'hidden'}}).style.overflow,'scroll-y');
  }
  bad(()=>List({...props,items:[items[0],items[0]]}));bad(()=>List({...props,items:new Set(items)}));
  bad(()=>List({...props,key:''}));bad(()=>List({...props,readOnly:null}));bad(()=>List({...props,children:ui.text({text:'bad'})}));
  bad(()=>List({...props,modifiers:[n=>({...n,children:[]})]}));
  for(const patch of [{canMoveEarlier:1},{canMoveLater:null},{disabled:1},{onMoveEarlier:''},{onMoveEarlier:items[0].onMoveLater},{id:NaN}]) {
    bad(()=>List({...props,items:[{...items[0],...patch}]}));
  }
  const Bad=(virtual?reorder.virtual:reorder.define)('bad',{...def,presentItem:()=>ui.button({onClick:'nested'})});
  bad(()=>Bad({...props,items:[items[0]]}));
}
console.log(`Controlled reorder checks: ${checks}`);
