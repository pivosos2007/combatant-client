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
let headerCalls = 0, bodyCalls = 0;
const id = '表😀:table';
const columns = [
  { id: 1, width: 60, header: context => { headerCalls++; return ui.text({text:context.label}); },
    cell: (item,key,context) => { bodyCalls++; return ui.button({key:'button',onClick:'activate',
      children:ui.text({text:context.label+String(key)})}); } },
  { id: 1n, width: 30, cell: item => { bodyCalls++; return ui.text({text:item.name}); } },
];
const table = collection.virtualTable(id, item=>item.id, columns, {columnGap:4});
eq(Object.isFrozen(table),true); eq(table.contentWidth,94);
const context = {label:'H'};
const props = {key:'body',items:[],context,style:{width:100,height:40}};
const header = table.Header({key:'header',context});
const empty = table.Body(props);
eq(header.type,'row'); eq(header.children.length,2); eq(header.children[1].children.length,0);
eq(header.children[0].children[0].props.text,'H'); eq(headerCalls,1); eq(bodyCalls,0);
eq(empty.type,'scroll'); eq(empty.children.length,0); eq(empty.style.overflow,'scroll-y'); eq(empty.style.gap,0);
const rows = [{id:1,name:'one'},{id:1n,name:'big'},{id:'1',name:'string'}];
const first = table.Body({...props,items:rows});
eq(first.key,empty.key); eq(first.children.length,3); eq(headerCalls,1); eq(bodyCalls,6);
for(let i=0;i<rows.length;i++) {
  const direct = first.children[i], row = direct.children[0];
  eq(direct.key,collection.virtualKey(id,rows[i].id)); eq(direct.props.interactive,false);
  eq(row.type,'row'); eq(row.style,header.style);
  eq(row.children.map(cell=>cell.key),['n:1','b:1']);
  eq(row.children.map(cell=>cell.style),header.children.map(cell=>cell.style));
  eq(row.children[0].children[0].events.click,'activate');
  eq(row.children[1].children[0].props.text,rows[i].name);
}
const reordered = table.Body({...props,items:[rows[2],rows[0]]});
eq(reordered.children.map(row=>row.key),[first.children[2].key,first.children[0].key]);
eq(bodyCalls,10); eq(headerCalls,1);
const parent = ui.column({key:'root',children:[header,reordered]});
eq(parent.children.length,2); eq(parent.children[1].children.length,2);
columns[0].width=100; columns[0].cell=()=>{throw Error('replaced callback');};
columns.pop();
const after = table.Body({...props,items:[rows[0]]});
eq(after.children[0].children[0].children.map(cell=>cell.style.width),[60,30]);
eq(table.contentWidth,94); eq(bodyCalls,12);
eq(table.Header({key:'header',context:{label:'new'}}).key,header.key);
eq(headerCalls,2);
bad(()=>table.Header({key:'',context})); bad(()=>table.Header({key:'header',context,children:[]}));
bad(()=>table.Body({...props,items:[rows[0],rows[0]]}));
const bare = [{id:'only',width:10,cell:item=>ui.text({text:String(item)})}];
const noHeader = collection.virtualTable('bare',x=>x,bare);
eq(noHeader.Header,null); eq(noHeader.contentWidth,10);
eq(noHeader.Body({key:'body',items:[1]}).children.length,1);
bad(()=>collection.virtualTable('bad',x=>x,bare,{rowGap:2}));
bad(()=>collection.virtualTable('bad',x=>x,[]));
bad(()=>collection.virtualTable('bad',x=>x,[...bare,...bare]));
bad(()=>collection.virtualTable('bad',x=>x,[{...bare[0],width:0}]));
bad(()=>collection.virtualTable('bad',x=>x,bare,{columnGap:-1}));
bad(()=>collection.virtualTable('bad',x=>x,[{...bare[0],width:3e38},{...bare[0],id:'other',width:3e38}]));
const ordinary = collection.table('ordinary',x=>x,bare,{rowGap:5,columnGap:2});
const regular = ordinary({key:'regular',items:[1,2]});
eq(regular.style.gap,5); eq(regular.children.length,2); eq(regular.children[0].children[0].style.width,10);
// Host width updates do not rebuild the column definitions or viewport identity.
const changedWidths = Object.freeze([42.25, 55.1]);
const expectedWidths = changedWidths.map(Math.fround);
const expectedWidth = Math.fround(Math.fround(expectedWidths[0] + expectedWidths[1]) + 4);
eq(table.contentWidthFor(changedWidths), expectedWidth);
const changedHeader = table.Header({key:'header',context,widths:changedWidths});
const changedBody = table.Body({...props,items:[rows[2],rows[0]],widths:changedWidths});
eq(changedHeader.key,header.key); eq(changedBody.key,first.key);
eq(changedBody.children.map(row=>row.key),[first.children[2].key,first.children[0].key]);
eq(changedHeader.children.map(cell=>cell.style.width),expectedWidths);
for (const direct of changedBody.children) {
  const row=direct.children[0];
  eq(row.children.map(cell=>cell.key),['n:1','b:1']);
  eq(row.children.map(cell=>cell.style),changedHeader.children.map(cell=>cell.style));
  eq(row.children[0].children[0].events.click,'activate');
}
const restored = table.Body({...props,items:rows});
eq(restored.children[0].children[0].children.map(cell=>cell.style.width),[60,30]);
eq(restored.children.map(row=>row.key),first.children.map(row=>row.key));
eq(table.contentWidth,94);
eq(table.Body({...props,widths:changedWidths}).key,empty.key);
eq(noHeader.contentWidthFor([15.5]),15.5);
eq(noHeader.Body({key:'body',items:[1],widths:[15.5]}).children[0].children[0].children[0].style.width,15.5);
let reads=0;
const measured=[0,0];
Object.defineProperty(measured,0,{get(){reads++;return 60;}});
Object.defineProperty(measured,1,{get(){reads++;return 30;}});
table.Body({...props,items:rows,widths:measured}); eq(reads,2);
table.Header({key:'header',context,widths:measured}); eq(reads,4);
eq(table.contentWidthFor(measured),94); eq(reads,6);
const beforeInvalid=[headerCalls,bodyCalls];
for(const widths of [null,[],[1],[1,2,3],[1,,],['1',2],[NaN,2],[Infinity,2],[-1,2],[0,2],[Number.MIN_VALUE,2],[1,Number.MAX_VALUE],[3e38,3e38]]) {
  bad(()=>table.contentWidthFor(widths));
  bad(()=>table.Header({key:'header',context,widths}));
  bad(()=>table.Body({...props,items:rows,widths}));
  bad(()=>table.Body({...props,widths})); // invalid geometry fails even at empty bootstrap
}
eq([headerCalls,bodyCalls],beforeInvalid);
// Only the virtual table owns this override; ordinary viewport props are unchanged.
const generic=collection.virtual('generic','y',x=>x,x=>ui.text(String(x)));
bad(()=>generic({key:'body',items:[1],widths:[1]}));
console.log(`virtual table: ${assertions} assertions (${globalThis.__combatant_ui_validation?'strict':'release'})`);
