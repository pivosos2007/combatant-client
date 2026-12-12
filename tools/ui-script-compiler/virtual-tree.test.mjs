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
function eq(actual, expected) { assert.deepEqual(actual, expected); assertions++; }
function bad(fn) { assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError); assertions++; }
const id = '樹😀:rows';
const item = (id, depth, expandable, expanded) => Object.freeze({id, depth, expandable, expanded});
const row = ui.component('TreeRow', {}, (props, scope) => ui.button({key:scope.key,
  onClick:props.expandable ? 'test:expand' : undefined, style:{height:20},
  children:ui.text({text:props.label,interactive:false})}));
let reads = 0, renders = 0;
const definition = {
  stateOf: (item, key, context) => { reads++; eq(key,item.id); eq(context.label,'tree'); return item; },
  render: (item,key,state,context) => {
    renders++; eq(state,{depth:item.depth===0?0:item.depth,expandable:item.expandable,expanded:item.expanded,selected:false});
    return row({key:'body',expandable:state.expandable,label:`${context.label}:${state.depth}:${state.expanded}:${key}`});
  },
};
const Tree = collection.virtualTree(id, item=>item.id, definition);
const props = {key:'owner',items:[],context:{label:'tree'},style:{width:100,height:40}};
const empty = Tree(props);
eq(empty.type,'scroll'); eq(empty.style.overflow,'scroll-y'); eq(empty.style.gap,0);
eq(empty.children.length,0); eq(reads,0); eq(renders,0);
// The first row can be deep inside a branch whose ancestors are outside the ticket.
const rows = Object.freeze([item(1,4,true,true),item(1n,5,false,false),item('1',3,true,false),item('last',255,false,false)]);
const first = Tree({...props,items:rows});
eq(first.key,empty.key); eq(first.children.length,4); eq(reads,4); eq(renders,4);
for(let i=0;i<rows.length;i++) {
  const direct = first.children[i], child = direct.children[0];
  eq(direct.key,collection.virtualKey(id,rows[i].id)); eq(direct.props.interactive,false);
  eq(child.key.startsWith('@component:'),true);
  eq(child.children[0].props.text,`tree:${rows[i].depth}:${rows[i].expanded}:${rows[i].id}`);
  eq(child.events.click,rows[i].expandable?'test:expand':undefined);
}
const next = Tree({...props,items:[rows[2],rows[0]]});
eq(next.children.map(child=>child.key),[first.children[2].key,first.children[0].key]);
eq(reads,6); eq(renders,6);
const closed = Tree({...props,items:[item(1,0,true,false)]});
eq(closed.children[0].key,first.children[0].key);
eq(closed.children[0].children[0].key,first.children[0].children[0].key);
eq(closed.children[0].children[0].children[0].props.text,'tree:0:false:1');
eq(rows[0].expanded,true); eq(reads,7); eq(renders,7);
definition.stateOf = ()=>{throw Error('replaced callback');};
definition.render = ()=>{throw Error('replaced callback');};
Tree({...props,items:[item('zero',-0,false,false)]}); eq(reads,8); eq(renders,8);
bad(()=>Tree({...props,items:[rows[0],rows[0]]}));
bad(()=>Tree({...props,items:new Set(rows)}));
bad(()=>Tree({...props,expanded:[1]}));
bad(()=>Tree({...props,children:ui.text({text:'x'})}));
bad(()=>Tree({...props,modifiers:[x=>x]}));
bad(()=>collection.virtualTree('x',x=>x,{render:x=>ui.text({text:String(x)})}));
bad(()=>collection.virtualTree('x',x=>x,{...definition,childrenOf:()=>[]}));
bad(()=>collection.virtualTree(' ',x=>x,definition));
const invalid = [null,undefined,[],1,{depth:-1,expandable:false,expanded:false},
  {depth:256,expandable:false,expanded:false},{depth:1.5,expandable:false,expanded:false},
  {depth:NaN,expandable:false,expanded:false},{depth:'1',expandable:false,expanded:false},
  {depth:0,expandable:1,expanded:false},{depth:0,expandable:true},
  {depth:0,expandable:false,expanded:true}];
for(const state of invalid) {
  const Invalid = collection.virtualTree('invalid',x=>x,{stateOf:()=>state,render:()=>{throw Error('invalid state reached renderer');}});
  bad(()=>Invalid({key:'owner',items:[1]}));
}
let offscreen = 0;
const Large = collection.virtualTree('large',x=>x.id,{stateOf:x=>x,
  render:(_item,key,state)=>{offscreen++;return ui.text({text:`${state.depth}:${key}`});}});
const huge = Array.from({length:8192},(_,i)=>item(i,i%256,false,false));
const window = Large({key:'owner',items:huge});
eq(window.children.length,8192); eq(offscreen,8192);
bad(()=>Large({key:'owner',items:[...huge,item(8192,0,false,false)]})); eq(offscreen,8192);
// Selection is a host snapshot, independent of expansion and the visible window.
const selectedKeys = Object.freeze([1n, 'last', 9007199254740993n]);
const Selection = collection.virtualTree(id, item=>item.id, {
  stateOf: item=>item,
  render: (_item,key,state) => row({key:'body', expandable:state.expandable,
    label:`${typeof key}:${key}:${state.selected}`}),
});
const label = direct=>direct.children[0].children[0].props.text;
const initialSelection = Selection({...props,items:rows,selectedKeys});
eq(initialSelection.children.map(label),['number:1:false','bigint:1:true','string:1:false','string:last:true']);
const emptySelection = Selection({...props,selectedKeys});
eq(emptySelection.key,initialSelection.key); eq(emptySelection.children.length,0);
const shiftedSelection = Selection({...props,items:[rows[3],rows[2],item(9007199254740993n,8,false,false)],selectedKeys});
eq(shiftedSelection.children.map(label),['string:last:true','string:1:false','bigint:9007199254740993:true']);
eq(shiftedSelection.children[0].key,initialSelection.children[3].key);
eq(shiftedSelection.children[0].children[0].key,initialSelection.children[3].children[0].key);
const deselected = Selection({...props,items:[rows[3]],selectedKeys:[]});
eq(deselected.children[0].key,shiftedSelection.children[0].key);
eq(label(deselected.children[0]),'string:last:false');
eq(selectedKeys,[1n,'last',9007199254740993n]);
for(const malformed of [null,1,new Set([1]),[1,1],[0,-0],[NaN],[' '],[1n<<4096n],Array(1)]) {
  bad(()=>Selection({...props,selectedKeys:malformed}));
}
const injected = Selection({...props,items:[{...rows[0],selected:true}]});
eq(label(injected.children[0]),'number:1:false'); // source row cannot override selection
const deep = item(9007199254740993n,1,false,false);
const parentRow = Object.freeze({...item(1,0,true,false),children:Object.freeze([deep])});
let childReads = 0;
const Eager = collection.tree('eager-selection', item=>item.id, {
  hasChildren:item=>item.expandable,
  childrenOf:item=>{childReads++;return item.children;},
  render:(_item,key,state)=>ui.text({text:`${key}:${state.depth}:${state.selected}`}),
});
const eagerProps = {key:'tree',items:[parentRow],selectedKeys:[deep.id]};
const folded = Eager({...eagerProps,expanded:[]});
eq(folded.children.length,1); eq(childReads,0); eq(folded.children[0].props.text,'1:0:false');
const unfolded = Eager({...eagerProps,expanded:[parentRow.id]});
eq(childReads,1); eq(unfolded.children[0].key,folded.children[0].key);
eq(unfolded.children[1].props.text,`${deep.id}:1:true`);
const reopened = Eager({...eagerProps,expanded:[parentRow.id],selectedKeys:[parentRow.id]});
eq(reopened.children[1].key,unfolded.children[1].key); eq(reopened.children[1].props.text,`${deep.id}:1:false`);
eq(reopened.children[0].props.text,'1:0:true');
bad(()=>Eager({...eagerProps,expanded:[],selectedKeys:[deep.id,deep.id]}));
console.log(`virtual tree: ${assertions} assertions (${globalThis.__combatant_ui_validation?'strict':'release'})`);
