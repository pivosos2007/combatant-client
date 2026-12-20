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
const t = layout.track;
const node = ui.panel({key:'grid',style:{padding:4}});

const repeated = t.repeat(2, 20, t.fr(1), t.minmaxFr(32, 2));
assert.equal(repeated, '20 1fr minmax(32,2fr) 20 1fr minmax(32,2fr)');
assert.equal(t.repeat(1, '\t auto  2fr\n'), 'auto 2fr');
assert.equal(t.repeat(2, t.repeat(2, 'auto')), 'auto auto auto auto');
assert.equal(t.repeat(3, -0), '0 0 0');
assert.equal(t.repeat(2, t.minmax(8, 'auto')), 'minmax(8,auto) minmax(8,auto)');

const columns = [12, repeated, '  auto\t2fr  ', 24];
const expected = '12 ' + repeated + ' auto 2fr 24';
const rows = t.repeat(2, 16, 'auto');
const direct = layout.grid({columns, rows:[rows]});
const profile = layout.profile({grid:{columns, rows:[rows]}});
const responsive = layout.responsive({flow:{direction:'row'}}, [
  {minWidth:100,layout:{grid:{columns,rows:[rows]}}},
  {minWidth:200,layout:{flow:{direction:'column'}}},
  {minWidth:300,layout:{grid:{columns}}},
]);
const adaptive = layout.adaptive({flow:{direction:'row'}}, [
  {minWidth:100,minHeight:50,layout:{grid:{columns,rows:[rows]}}},
]);
columns[1] = '999';
for (const modifier of [direct, profile, responsive(100), adaptive(100,50)]) {
  const result = modifier(node);
  assert.equal(result.key, node.key);
  assert.equal(result.type, node.type);
  assert.equal(result.style.gridTemplateColumns, expected);
  assert.equal(result.style.gridTemplateRows, rows);
}
assert.equal(responsive(200)(node).style.gridTemplateColumns, 'none');
assert.equal(responsive(200)(node).style.gridTemplateRows, 'none');
assert.equal(responsive(300)(node).style.gridTemplateColumns, expected);
assert.equal(responsive(300)(node).style.gridTemplateRows, 'none');
assert.equal(adaptive(100,49)(node).style.gridTemplateColumns, 'none');
assert.equal(layout.grid({columns:'none'})(direct(node)).style.gridTemplateRows, 'none');
assert.equal(ui.panel({gridTemplateColumns:expected}).style.gridTemplateColumns, expected);
assert.equal(ui.h('panel',{gridTemplateColumns:expected}).style.gridTemplateColumns, expected);
assert.equal(responsive(101), responsive(199));

for (const count of [0,-1,1.5,NaN,Infinity,65537,'2',true]) {
  assert.throws(() => t.repeat(count, 'auto'), RangeError);
}
for (const pattern of [[],['none'],['auto none'],['repeat(2,auto)'],['auto-fit'],['0fr'],['minmax(5,2)'],[true],[{}],['  '],[Infinity],[-1]]) {
  assert.throws(() => t.repeat(2,...pattern), TypeError);
}
assert.throws(() => t.repeat(32769,'auto','auto'), TypeError);
const maximum = t.repeat(32768,'auto',0);
assert.equal(maximum.length, 7*32768-1);
assert.throws(() => layout.grid({columns:[maximum,'auto']}), TypeError);
assert.throws(() => layout.grid({rows:[maximum,0]}), TypeError);
assert.throws(() => layout.grid({columns:['none']}), TypeError);
assert.throws(() => layout.grid({columns:[]}), TypeError);
assert.throws(() => layout.grid({columns:new Array(2)}), TypeError);
assert.throws(() => layout.grid({columns:new Array(65537).fill('auto')}), TypeError);
assert.equal(layout.grid({columns:[maximum]})(node).style.gridTemplateColumns, maximum);
// Every layout entry point accepts the same supported style vocabulary as JSX.
const flowAliases = {direction:'horizontal', align:'fill', justify:'space-between'};
const flowStyle = {flexDirection:'row', alignItems:'stretch', justifyContent:'between'};
for (const modifier of [
  layout.flow(flowAliases),
  layout.profile({flow:flowAliases}),
  layout.responsiveFlow({direction:'column'},[{minWidth:100,flow:flowAliases}])(100),
  layout.responsive({},[{minWidth:100,layout:{flow:flowAliases}}])(100),
  layout.adaptive({},[{minHeight:50,layout:{flow:flowAliases}}])(100,50),
]) {
  const result = ui.modify(node, modifier);
  for (const [key,value] of Object.entries(flowStyle)) assert.equal(result.style[key], value);
  assert.equal(result.key,node.key);
  assert.equal(result.style.paddingLeft,4);
}
const gridAliases = {columns:[10],align:'middle',justify:'space-between'};
for (const modifier of [
  layout.grid(gridAliases), layout.profile({grid:gridAliases}),
  layout.responsive({},[{minWidth:100,layout:{grid:gridAliases}}])(100),
  layout.adaptive({},[{minHeight:50,layout:{grid:gridAliases}}])(100,50),
]) {
  const result = modifier(node);
  assert.equal(result.style.alignItems,'center');
  assert.equal(result.style.justifyContent,'between');
  assert.equal(result.style.gridTemplateColumns,'10');
}
for (const [alias,canonical] of [['clip','hidden'],['x','scroll-x'],['y','scroll-y'],['auto','scroll']]) {
  const target = canonical === 'hidden' ? node : ui.scroll({key:'scroll'});
  for (const modifier of [layout.viewport(alias),layout.profile({viewport:alias})]) {
    const result = modifier(target);
    assert.equal(result.style.overflow,canonical);
    assert.equal(result.style.clip,true);
    assert.equal(result.key,target.key);
  }
  assert.throws(() => layout.viewport(alias)(canonical === 'hidden' ? ui.scroll() : node),TypeError);
}
for (const mode of ['flow','relative','static']) {
  assert.equal(layout.position({mode})(node).style.position,'relative');
  assert.throws(() => layout.position({mode,left:1}),TypeError);
}
// No new native modes are implied by accepting the existing alias vocabulary.
for (const [field,value] of [['direction','row-reverse'],['align','baseline'],['justify','baseline']]) {
  assert.throws(() => layout.flow({direction:'row',[field]:value}),TypeError);
}
for (const [alias, canonical] of [['around','around'],['space-around','around'],['evenly','evenly'],['space-evenly','evenly']]) {
  assert.equal(layout.flow({direction:'row',justify:alias})(node).style.justifyContent, canonical);
  assert.equal(layout.grid({columns:[10],justify:alias})(node).style.justifyContent, canonical);
}
assert.throws(() => layout.grid({columns:[10],align:'baseline'}),TypeError);
assert.throws(() => layout.viewport('overlay'),TypeError);
assert.throws(() => layout.position({mode:'sticky'}),TypeError);
console.log('grid repeat and canonical layout vocabulary fixtures');
