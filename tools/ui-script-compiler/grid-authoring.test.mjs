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
const { layout } = await import(new URL('layout.js', api));

const good = ['0','auto','20 2fr','minmax(2,auto)','minmax(1,2fr)','minmax(0,1e2)',
  '1e-45','0e-9999',' 1\t2\u2000auto ','none',' \u3000none\t'];
for (const value of good) {
  const expected = ui.panel({style:{gridTemplateColumns:value}}).style.gridTemplateColumns;
  assert.equal(ui.h('panel',{gridTemplateColumns:value}).style.gridTemplateColumns,expected);
  assert.equal(layout.grid({columns:value})(ui.panel()).style.gridTemplateColumns,expected);
  assert.equal(ui.styleModifier({gridTemplateColumns:value})(ui.panel()).style.gridTemplateColumns,expected);
  assert.equal(ui.styleRecipe({base:{gridTemplateColumns:value}})().gridTemplateColumns,expected);
}
const bad = [20,true,[],'',' ','none auto','AUTO','1px','50%','repeat(2,1fr)','-1','+1','0fr','0.0fr',
  'NaN','Infinity','0x10','1.2.3','1e9999','1e-9999','1e-46','minmax(5,2)','minmax(0,0fr)',
  'minmax(auto,2fr)','minmax(1, 2)','minmax(1,2,3)','minmax(1,)','minmax(,2)','9'.repeat(97),
  '0\u00a01','\ufeff0','0\u20071','0\u202f1'];
for (const value of bad) for (const key of ['gridTemplateColumns','gridTemplateRows']) {
  assert.throws(() => ui.panel({style:{[key]:value}}),TypeError);
  assert.throws(() => ui.panel({[key]:value}),TypeError);
  assert.throws(() => ui.styleRecipe({base:{[key]:value}}),TypeError);
}
for (const key of ['gridRow','gridColumn','rowSpan','columnSpan']) {
  const span = key.endsWith('Span');
  for (const value of span ? [1,65536] : [0,-0,65535,'auto']) {
    const expected = Object.is(value,-0) ? 0 : value;
    assert.equal(ui.panel({style:{[key]:value}}).style[key],expected);
    assert.equal(ui.panel({[key]:value}).style[key],expected);
    assert.equal(ui.styleModifier({[key]:value})(ui.panel()).style[key],expected);
  }
  for (const value of [-1,65537,1.5,NaN,Infinity,'2','AUTO',true,{},...(span?[0,'auto']:[65536])]) {
    assert.throws(() => ui.panel({style:{[key]:value}}),TypeError);
    assert.throws(() => ui.panel({[key]:value}),TypeError);
    assert.throws(() => ui.styleRecipe({base:{[key]:value}}),TypeError);
  }
}
assert.equal(ui.panel({style:{gridTemplateColumns:'0 '.repeat(65536)}}).style.gridTemplateColumns.split(' ').length,65536);
assert.throws(() => ui.panel({style:{gridTemplateColumns:'0 '.repeat(65537)}}),TypeError);
assert.throws(() => ui.panel({style:{gridTemplateColumns:' '.repeat(65536*97+1)}}),TypeError);
assert.throws(() => ui.panel({style:{gridTemplateColumns:'none',gridTemplateRows:'auto'}}),TypeError);
assert.throws(() => ui.panel({style:{gridRow:65535,rowSpan:2}}),TypeError);

const original = ui.panel({key:'x',style:{gridTemplateColumns:'10 1fr',gridTemplateRows:'8',gridColumn:0,columnSpan:2,gap:5}});
const t = layout.track;
assert.equal(t.fixed(12.5),'12.5');
assert.equal(t.fr(2),'2fr');
assert.equal(t.minmax(3,10),'minmax(3,10)');
assert.equal(t.minmaxFr(2,1),'minmax(2,1fr)');
assert.equal(t.minmax(0,'auto'),'minmax(0,auto)');
assert.throws(() => t.fr(0),TypeError);
assert.throws(() => t.fixed(Number.MIN_VALUE),TypeError);
assert.throws(() => t.minmax(3,2),TypeError);
for (const columns of [[],['none'],Array(2),[null]]) assert.throws(() => layout.grid({columns}),TypeError);
assert.equal(layout.grid({columns:['1 2']})(ui.panel()).style.gridTemplateColumns,'1 2');
const tracks = [t.fixed(20),t.auto(),t.fr(3)];
const modifier = layout.grid({columns:tracks});
tracks[0] = '100';
const changed = modifier(original);
assert.equal(changed.style.gridTemplateColumns,'20 auto 3fr');
assert.equal(changed.style.gridTemplateRows,'8');
assert.equal(changed.key,original.key);
assert.equal(changed.style.columnSpan,2);
assert.equal(original.style.gridTemplateColumns,'10 1fr');
const cleared = layout.flow({direction:'column'})(original);
assert.equal(cleared.style.gridTemplateColumns,'none');
assert.equal(cleared.style.gridTemplateRows,'none');
assert.equal(cleared.style.columnSpan,2);
assert.equal(layout.grid({columns:[10,20]})(cleared).style.gridTemplateRows,'none');
assert.equal(layout.grid({columns:null,rows:null})(original).style.gridTemplateColumns,'10 1fr');
assert.equal(layout.gridItem({column:'auto',columnSpan:1})(original).style.gridColumn,'auto');

const recipe = ui.styleRecipe({base:{gridTemplateColumns:'10 1fr',gridTemplateRows:'8'},
  variants:{mode:{flow:{gridTemplateColumns:'none'},grid:{gridTemplateColumns:'1fr'}}},defaults:{mode:'flow'}});
assert.equal(recipe().gridTemplateRows,'none');
assert.equal(recipe({}, {override:{gridTemplateColumns:'1fr'}}).gridTemplateRows,'none');
assert.equal(ui.style({gridTemplateColumns:'10',gridTemplateRows:'4'},{gridTemplateColumns:' none '},
  {gridTemplateColumns:'20'}).gridTemplateRows,'none');
assert.equal(ui.style({gridColumn:0},{gridColumn:null}).gridColumn,0);
const select = layout.responsive({grid:{columns:[10,20],rows:[8]},gridItem:{column:1}},[
  {minWidth:100,layout:{flow:{direction:'row'}}},{minWidth:200,layout:{grid:{columns:[t.fr(1)]}}}]);
assert.equal(select(99)(original).style.gridTemplateRows,'8');
assert.equal(select(100)(original).style.gridTemplateColumns,'none');
assert.equal(select(200)(original).style.gridTemplateColumns,'1fr');
assert.equal(select(200)(original).style.gridTemplateRows,'none');
assert.equal(select(200)(original).style.gridColumn,1);
const adaptive = layout.adaptive({grid:{columns:[10,20],rows:[8]}},[
  {minWidth:100,layout:{flow:{direction:'column'}}},{minHeight:100,layout:{grid:{columns:[t.fr(2)]}}}]);
assert.equal(adaptive(100,50)(original).style.gridTemplateColumns,'none');
assert.equal(adaptive(50,100)(original).style.gridTemplateRows,'8');
assert.throws(() => layout.profile({flow:{direction:'row'},grid:{columns:[20]}}),TypeError);
assert.throws(() => layout.grid({columns:[10]})(ui.text('x')),TypeError);
assert.throws(() => layout.gridItem({row:65535,rowSpan:2}),TypeError);
assert.equal(layout.frame({width:'50%',aspectRatio:2})(original).style.width,'50%');
assert.equal(layout.frame({width:0})(original).style.width,0);
assert.equal(ui.style({width:'50%'},{width:null}).width,'50%');
console.log('Grid authoring: '+(globalThis.__combatant_ui_validation?'strict':'release')+' OK');
