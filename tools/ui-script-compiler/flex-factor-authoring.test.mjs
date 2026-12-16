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

let count = 0;
for (const [key, alias] of [['flexGrow', 'grow'], ['flexShrink', 'shrink']]) {
  const node = ui.panel({key:'x',style:{[key]:2}});
  const paths = [
    v => ui.panel({style:{[key]:v}}).style[key],
    v => ui.panel({[key]:v}).style[key],
    v => ui.h('panel',{[key]:v}).style[key],
    v => ui.panel({style:{[alias]:v}}).style[key],
    v => ui.panel({[alias]:v}).style[key],
    v => ui.styleModifier({[key]:v})(node).style[key],
    v => ui.styleRecipe({base:{[key]:v}})()[key],
    v => layout.frame({[key]:v})(node).style[key],
    v => ui.style({[key]:v})[key],
    v => layout.profile({frame:{[key]:v}})(node).style[key],
    v => layout.responsive({},[{minWidth:10,layout:{frame:{[key]:v}}}])(10)(node).style[key],
    v => layout.adaptive({},[{minWidth:10,layout:{frame:{[key]:v}}}])(10,10)(node).style[key],
  ];
  for (const value of [0,-0,0.25,2,2**-149,Number.MIN_VALUE,Math.fround(3.4028234663852886e38)]) {
    for (const read of paths) { assert.equal(read(value),value===0?0:value); count++; }
  }
  for (const value of [-1,-Number.MIN_VALUE,NaN,Infinity,-Infinity,Number.MAX_VALUE,true,{},[],'2','50%','auto']) {
    for (const read of paths) { assert.throws(()=>read(value),TypeError); count++; }
  }
  for (const value of [null,undefined]) {
    const inherit = [
      () => ui.style({[key]:2},{[key]:value})[key],
      () => ui.styleModifier({[key]:value})(node).style[key],
      () => layout.frame({[key]:value})(node).style[key],
      () => layout.responsive({frame:{[key]:2}},[{minWidth:10,layout:{frame:{[key]:value}}}])(10)(node).style[key],
      () => layout.adaptive({frame:{[key]:2}},[{minWidth:10,layout:{frame:{[key]:value}}}])(10,10)(node).style[key],
    ];
    for (const read of inherit) { assert.equal(read(),2); count++; }
  }
}
console.log(`flex factor authoring: ${count} assertions`);
