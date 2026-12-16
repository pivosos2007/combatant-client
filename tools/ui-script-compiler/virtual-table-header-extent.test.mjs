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
const {ui} = await import(new URL('ui.js', api));
const {collection} = await import(new URL('collection.js', api));
const {tableView} = await import(new URL('table-view.js', api));
const table = collection.virtualTable('frame', row => row.id, [
  {id:'name',width:100,header:h=>ui.text({text:'Header',style:{height:h}}),
    cell:r=>ui.text({text:r.id,style:{height:20}})},
  {id:'desc',width:120,cell:r=>ui.text({text:r.id,style:{height:20}})}
], {columnGap:4});
const frame = (headerHeight, context, items, widths) => tableView.virtualFrame(table, {
  key:'frame',viewportWidth:140,viewportHeight:100,headerHeight,context,items,widths
});
const first = [{id:'a'},{id:'b'}], next = [{id:'b'},{id:'c'}];
const [h0,b0] = frame(24,60,first).children[0].children;
for (const h of [12,24,40]) for (const intrinsic of [8,24,60])
for (const widths of [undefined,[120,80],[60,60]]) {
  const [header,body] = frame(h,intrinsic,next,widths).children[0].children;
  assert.equal(header.style.height,h);
  assert.equal(header.style.clip,true);
  assert.equal(header.style.overflow,'hidden');
  assert.equal(header.style.flexShrink,0);
  assert.equal(body.style.height,100-h);
  assert.equal(header.style.height+body.style.height,100);
  assert.equal(header.key,h0.key);
  assert.equal(body.key,b0.key);
  assert.equal(body.children[0].key,b0.children[1].key);
  assert.equal(header.children[0].style.width,body.children[0].children[0].children[0].style.width);
  assert.equal(header.children[1].style.width,body.children[0].children[0].children[1].style.width);
}
assert.equal(table.Header({key:'header',context:60}).style.height,undefined);
for (const height of [0,-1,NaN,Infinity,'24',2**-150]) {
  assert.throws(()=>table.Header({key:'header',context:60,height}),TypeError);
}
assert.equal(table.Header({key:'header',context:60,height:24.1}).style.height,Math.fround(24.1));
console.log('virtual table header extent: 62 cases');
