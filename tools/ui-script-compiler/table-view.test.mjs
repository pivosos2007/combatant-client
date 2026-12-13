/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
const base = '../../src/main/resources/assets/combatant/ui/api/';
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL(base+'ui.contract.json', import.meta.url),'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict') || process.env.UI_VALIDATION === 'strict';
const {ui} = await import(base+'ui.js');
globalThis.ui = ui;
const {collection} = await import(base+'collection.js');
const {tableView} = await import(base+'table-view.js');
const {SpectrumTable} = await import(base+'kits/adobe/spectrum2/table.js');
const all = node => [node, ...node.children.flatMap(all)];
const find = (node,key) => all(node).find(child=>child.key===key);
const columns = [{id:'name',weight:2,sortable:true,onSort:'sort:name'}, {id:'size',weight:1,sortable:true,onSort:'sort:size'}];
const rows = [{id:'a',name:'A',size:1,onClick:'row:a'}, {id:'b',name:'B',size:2,onClick:'row:b'},
  {id:'c',name:'C',size:3,disabled:true,onClick:'row:c'}, {id:'d',name:'D',size:4,readOnly:true,onClick:'row:d'}];
for(const width of [260,480,600,1000])for(const leadingWidth of [0,42]){
  const plan=tableView.columns(columns,{width,leadingWidth,sort:{column:'size',direction:'desc'}});
  assert.ok(Object.isFrozen(plan)&&Object.isFrozen(plan.widths));
  assert.ok(Math.abs(plan.widths.reduce((a,b)=>a+b,leadingWidth)-width)<.001);
  assert.equal(plan.tracks[0].direction,null);assert.equal(plan.tracks[1].direction,'desc');
  assert.equal(plan.tracks[1].action,'sort:size');
}
for(const invalid of [[],[columns[0],columns[0]],[{id:'a',weight:0}],[{id:'a',weight:Infinity}],[{id:'a',sortable:true,onSort:''}]]){
  assert.throws(()=>tableView.columns(invalid,{width:480}),TypeError);
}
assert.throws(()=>tableView.columns(columns,{width:480,sort:{column:'unknown',direction:'asc'}}),TypeError);
assert.throws(()=>tableView.columns(columns,{width:480,sort:{column:'size',direction:'wrong'}}),TypeError);
const typed=tableView.columns([{id:1},{id:1n},{id:'1'}],{width:480});
assert.deepEqual(typed.tracks.map(c=>c.key),[1,1n,'1']);
for(const selectedKeys of [[],['offscreen'],['a'],['a','b'],['c','d'],['a','b','offscreen']]){
  for(const scope of ['complete','window'])for(const readOnly of [false,true])for(const disabled of [false,true]){
    const r=tableView.rows(rows,{selectionMode:'multiple',selectedKeys,scope,readOnly,disabled,onSelectAll:'all'});
    const n=selectedKeys.filter(k=>k==='a'||k==='b').length;
    assert.equal(r.summary.eligible,2);assert.equal(r.summary.selected,n);
    assert.equal(r.summary.state,n===0?'none':n===2?'all':'mixed');
    assert.equal(r.summary.action,scope==='complete'&&!readOnly&&!disabled?'all':null);
    assert.deepEqual(r.entries.map(e=>e.selected),rows.map(e=>selectedKeys.includes(e.id)));
  }
}
assert.equal(tableView.rows(rows.slice(2),{selectionMode:'multiple',scope:'complete',onSelectAll:'all'}).summary.state,'none');
assert.equal(tableView.rows(rows.slice(2),{selectionMode:'multiple',scope:'complete',onSelectAll:'all'}).summary.action,null);
assert.ok(tableView.rows(rows).entries.every(e=>e.blocked&&e.action===null));
assert.throws(()=>tableView.rows([rows[0],rows[0]]),TypeError);
const table=collection.virtualTable('table-view-test',row=>row.id,columns.map((c,i)=>({id:c.id,width:80+i*20,
  header:()=>ui.text({text:c.id,style:{height:24}}),cell:row=>ui.text({text:String(row[c.id]),style:{height:24}})})),{columnGap:4});
for(const widths of [undefined,[120,64],[160,180]]){
  const frame=tableView.virtualFrame(table,{key:'h',contentKey:'content',headerKey:'header',bodyKey:'body',
    viewportWidth:140,viewportHeight:100,headerHeight:24,widths,items:rows.slice(1,3)});
  const [header,body]=frame.children[0].children;
  assert.equal(frame.style.overflow,'scroll-x');assert.equal(body.type,'scroll');
  assert.equal(body.style.height,76);assert.equal(body.style.width,Math.max(140,widths?table.contentWidthFor(widths):table.contentWidth));
  assert.equal(body.children.length,2);
  assert.equal(body.children[0].key,collection.virtualKey('table-view-test','b'));
  assert.deepEqual(header.children.map(c=>c.style.width),body.children[0].children[0].children.map(c=>c.style.width));
}
assert.throws(()=>tableView.virtualFrame(table,{key:'h',viewportWidth:140,viewportHeight:24,headerHeight:24,items:[]}),TypeError);
for(const width of [260,480,600])for(const selectionMode of ['none','single','multiple'])for(const hideHeader of [false,true])for(const readOnly of [false,true]){
  const selectedIds=selectionMode==='multiple'?['a','b']:selectionMode==='single'?['a']:[];
  const props={key:'s',width,columns,rows,selectionMode,selectedIds,hideHeader,readOnly,onSelectAll:'all',sortColumn:'size',sortDirection:'desc'};
  const root=SpectrumTable.render(props);
  assert.equal(root.style.height,SpectrumTable.height(props));assert.equal(root.props.pointerEvents,'none');
  assert.equal(!!find(root,'s:header'),!hideHeader);
  for(const row of rows){
    const button=find(root,'s:row:'+row.id), cells=find(button,'s:row:'+row.id+':cells');
    assert.equal(button.style.position,undefined);assert.equal(button.props.stateValues.selected,selectedIds.includes(row.id));
    assert.equal(button.events.click,selectionMode==='none'||readOnly||row.disabled||row.readOnly?undefined:row.onClick);
    assert.ok(all(cells).every(n=>n.props.interactive===false&&n.props.pointerEvents==='none'));
    assert.ok(Math.abs(cells.children.reduce((sum,c)=>sum+c.style.width,0)-width)<.001);
    if(!hideHeader){
      assert.deepEqual(find(root,'s:header:cells').children.map(c=>c.style.width),cells.children.map(c=>c.style.width));
    }
  }
  const first=find(root,'s:row:a');
  assert.throws(()=>ui.modify(first,n=>({...n,events:{click:'unauthorized'}})),TypeError);
  assert.throws(()=>ui.modify(root,n=>({...n,children:[]})),TypeError);
  const next=SpectrumTable.render({...props,rows:rows.slice().reverse()});
  assert.equal(find(next,'s:row:a').key,first.key);
}
console.log('table-view tests passed');
