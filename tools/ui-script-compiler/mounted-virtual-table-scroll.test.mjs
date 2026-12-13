/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json',api),'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { collection } = await import(new URL('collection.js',api));
// Import the actual native resource, mapping only the resource import prefix in Node.
const source = readFileSync(new URL('../../src/test/resources/assets/combatant/ui/test/mounted-virtual-table-scroll.js',import.meta.url),'utf8');
const { render } = await import('data:text/javascript;base64,' + Buffer.from(
  source.replaceAll("from '../api/", "from '" + api.href)).toString('base64'));
const rows = ['one','two','three','four'].map((id,i)=>Object.freeze({id,label:id,detail:'detail '+id,expanded:i===2}));
const widths = Object.freeze([120,100,88]);
const paint = (rows,widths,selectedId='three')=>render({props:{rows,widths,selectedId}});
const content = root=>root.children[0];
const header = root=>content(root).children[0];
const body = root=>content(root).children[1];
const row = wrapper=>wrapper.children[0];
const trackWidths = node=>node.children.map(cell=>cell.style.width);
const name = wrapper=>row(wrapper).children[0].children[0].props.text;
const height = wrapper=>row(wrapper).children[0].children[0].style.height;
const bootstrap = render({props:{}});
assert.equal(bootstrap.type,'scroll');
assert.equal(bootstrap.style.overflow,'scroll-x');
assert.equal(bootstrap.style.clip,true);
assert.equal(bootstrap.style.width,180);
assert.equal(bootstrap.style.height,96);
assert.equal(bootstrap.props.scrollbar,false);
assert.equal(content(bootstrap).style.width,316);
assert.equal(content(bootstrap).style.flexShrink,0);
assert.equal(content(bootstrap).style.flexGrow,0);
assert.equal(header(bootstrap).type,'row');
assert.equal(body(bootstrap).type,'scroll');
assert.equal(body(bootstrap).style.overflow,'scroll-y');
assert.equal(body(bootstrap).style.clip,true);
assert.equal(body(bootstrap).style.width,316);
assert.equal(body(bootstrap).style.height,72);
assert.equal(body(bootstrap).children.length,0);
assert.equal(body(bootstrap).props.scrollbar,false);
assert.deepEqual(trackWidths(header(bootstrap)),widths);
const first = paint(rows.slice(0,2),widths);
const second = paint(rows.slice(1,3),widths);
for (const root of [first,second]) {
  assert.equal(root.key,bootstrap.key);
  assert.equal(content(root).key,content(bootstrap).key);
  assert.equal(header(root).key,header(bootstrap).key);
  assert.equal(body(root).key,body(bootstrap).key);
  assert.equal(body(root).children.length,2);
  for (const wrapper of body(root).children) {
    assert.deepEqual(trackWidths(row(wrapper)),trackWidths(header(root)));
    assert.equal(row(wrapper).style.gap,header(root).style.gap);
    assert.deepEqual(row(wrapper).children.map(c=>c.key),header(root).children.map(c=>c.key));
  }
}
assert.equal(body(first).children[1].key,body(second).children[0].key);
assert.equal(body(second).children[1].key,collection.virtualKey('mounted-table-scroll','three'));
assert.equal(name(body(second).children[1]),'[selected] three');
assert.equal(height(body(second).children[1]),48);
assert.equal(height(body(second).children[0]),24);
assert.equal(body(first).children.some(wrapper=>name(wrapper).startsWith('[selected]')),false);
const changedWidths = Object.freeze([80.25,74.5,65.125]);
const resized = paint([rows[2],rows[1]],changedWidths);
assert.equal(resized.key,second.key);
assert.equal(header(resized).key,header(second).key);
assert.equal(body(resized).key,body(second).key);
assert.equal(body(resized).style.width,Math.fround(Math.fround(Math.fround(80.25+74.5)+65.125)+8));
assert.equal(body(resized).style.width,content(resized).style.width);
assert.deepEqual(trackWidths(header(resized)),changedWidths);
assert.deepEqual(body(resized).children.map(n=>n.key),body(second).children.map(n=>n.key).reverse());
for(const wrapper of body(resized).children) assert.deepEqual(trackWidths(row(wrapper)),changedWidths);
const narrow = paint([rows[0]],[32,40,48]);
assert.equal(content(narrow).style.width,180);
assert.equal(body(narrow).style.width,180);
assert.deepEqual(trackWidths(header(narrow)),[32,40,48]);
for(const bad of [null,[],[1,2],[1,2,3,4],[1,,3],[0,2,3],[NaN,2,3],[Infinity,2,3]]) {
  assert.throws(()=>paint([],bad),e=>e instanceof TypeError || e instanceof RangeError);
}
assert.throws(()=>paint([rows[0],rows[0]],widths),TypeError);
assert.deepEqual(widths,[120,100,88]);
// Layout, wheel routing, actual pixel alignment and anchor preservation are native
// acceptance cases, not inferred from these detached authored node assertions.
console.log('mounted virtual table scroll authoring contract passed');
