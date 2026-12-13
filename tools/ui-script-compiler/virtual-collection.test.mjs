/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));
const { collection } = await import(new URL('collection.js', api));
let assertions = 0;
function eq(actual, expected) { assert.equal(actual, expected); assertions++; }
function bad(fn) { assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError); assertions++; }
const Item = ui.component('NestedRow', {}, (props, scope) => ui.button({key:scope.key,
  onClick:'test:row', children:ui.text({text:String(props.label),interactive:false})}));
const id = '界😀:items';
for (const axis of ['x','y']) {
  let calls = 0;
  const view = collection.virtual(id, axis, item => item, (item,key,context) => {
    calls++; eq(item,key);
    return Item({key:'body',label:String(item)+context});
  });
  const input = Object.freeze([1,'1',1n,9007199254740993n,'😀:']);
  const props = {key:'list',items:input,context:'a',style:{width:100,height:40},scrollbar:true,wheelStep:20,smoothScroll:false};
  const root = view(props);
  eq(root.type,'scroll'); eq(root.style.overflow,'scroll-'+axis); eq(root.style.clip,true); eq(root.style.gap,0);
  eq(root.style.flexDirection,axis==='x'?'row':'column'); eq(root.children.length,5);
  eq(root.props.scrollbar,true); eq(root.props.wheelStep,20); eq(root.props.smoothScroll,false);
  for(let i=0;i<input.length;i++) {
    const row=root.children[i];
    eq(row.key,collection.virtualKey(id,input[i])); eq(row.props.interactive,false);
    eq(row.props.pointerEvents,'none'); eq(row.children[0].events.click,'test:row');
    eq(row.children[0].key.startsWith('@component:'),true);
  }
  eq(calls,5);
  const empty=view({...props,items:[]}); eq(empty.key,root.key); eq(empty.children.length,0); eq(calls,5);
  const reordered=view({...props,items:[input[2],input[0]]});
  eq(reordered.children[0].key,root.children[2].key); eq(reordered.children[1].key,root.children[0].key);
  eq(calls,7);
  bad(()=>view({...props,items:[1,-0,0]}));
  const countBeforeOverflow = calls;
  bad(()=>view({...props,items:Array(8193)})); eq(calls,countBeforeOverflow);
  bad(()=>view({...props,items:new Set(input)})); bad(()=>view({...props,key:' '}));
  bad(()=>view({...props,children:[ui.text({text:'x'})]})); bad(()=>view({...props,modifiers:[x=>x]}));
  bad(()=>view({...props,slots:{x:ui.text({text:'x'})}})); bad(()=>view({...props,scrollbar:'true'}));
  bad(()=>view({...props,wheelStep:-1})); bad(()=>view({...props,items:[NaN]}));
  eq(view({...props,style:{width:100,height:40,overflow:'visible',clip:false,gap:9}}).style.overflow,'scroll-'+axis);
}
eq(collection.virtualKey('😀',1),'@collection:virtual:2:😀:n:1');
eq(collection.virtualKey('😀',1n),'@collection:virtual:2:😀:b:1');
eq(collection.virtualKey('😀','1'),'@collection:virtual:2:😀:s:1');
eq(collection.virtualKey('x',-0),collection.virtualKey('x',0));
bad(()=>collection.virtualKey('\uFEFF',1)); bad(()=>collection.virtualKey('id',9007199254740992));
bad(()=>collection.virtual('id','both',x=>x,()=>null));
// Projection validates the entire source, not only the requested window.
const mixed = [{id:1},{id:'1'},{id:1n},{id:0},{id:'outside'}];
let reads = 0;
const projected = collection.project(mixed, item=>{reads++;return item.id;}, [1n,1,'1',-0]);
assert.deepEqual(projected,[mixed[2],mixed[0],mixed[1],mixed[3]]);
eq(reads,mixed.length);
eq(projected[0],mixed[2]);
bad(()=>collection.project([...mixed,{id:'outside'}],item=>item.id,[1]));
bad(()=>collection.project([...mixed,{id:-0}],item=>item.id,[]));
bad(()=>collection.project(mixed,item=>item.id,[0,-0]));
bad(()=>collection.project(mixed,item=>item.id,['missing',1]));
bad(()=>collection.project([...mixed,{id:NaN}],item=>item.id,[]));
assert.deepEqual(collection.project(mixed,item=>item.id,[]),[]);

// Flat ownership expectations remain detached from the exposed child arrays.
const guarded = collection.virtual('guarded','y',x=>x,x=>Item({key:'body',label:x}));
const window = {key:'owner',items:[1,2]};
bad(()=>ui.modify(guarded(window),n=>{n.children.reverse();return n;}));
bad(()=>ui.modify(guarded(window),n=>{n.children[0].key='other';return n;}));
bad(()=>ui.modify(guarded(window),n=>{n.children[0].children[0].key='other';return n;}));
bad(()=>ui.modify(guarded(window),n=>{n.children[0].children[0]={...n.children[0].children[0]};return n;}));
eq(ui.modify(guarded(window),ui.styleModifier({width:100})).style.width,100);
eq(ui.modify(guarded({...window,items:[]}),n=>({...n,style:{...n.style,width:100}})).children.length,0);
console.log(`virtual collection: ${assertions} assertions (${globalThis.__combatant_ui_validation?'strict':'release'})`);
