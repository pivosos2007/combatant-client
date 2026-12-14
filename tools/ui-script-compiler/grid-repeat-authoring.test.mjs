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
console.log('grid repeat authoring fixtures');
