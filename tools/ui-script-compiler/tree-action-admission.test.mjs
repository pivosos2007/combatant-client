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
globalThis.ui = ui;
const { SpectrumTreeView: T } = await import(new URL('kits/adobe/spectrum2/tree-view.js', api));

const fixture = [
  {id:'branch', label:'Branch', children:[{id:'leaf', label:'Leaf'}]},
  {id:'select', onClick:'@mounted.1.select:select', children:[{id:'child', onClick:'@mounted.1.select:child'}]},
  {id:'toggle', onToggle:'@mounted.1.toggle:toggle', children:[{id:'nested'}]},
];
const keys = ['branch','branch:toggle','leaf','select','select:toggle','toggle','toggle:toggle'];
const find = (n,k) => n.key === k ? n : n.children.map(x => find(x,k)).find(Boolean);
const render = (opts = {}) => T.render({key:'t', items:fixture, expanded:['branch','select','toggle'], selected:'leaf', ...opts});
function checkActions(node, expected) {
  for (const [i,key] of keys.entries()) {
    const action = find(node, 't:item:' + key);
    assert.ok(action, key);
    assert.equal(action.props.disabled, expected[i] === undefined, key);
    assert.equal(action.events.click, expected[i], key);
  }
  assert.equal(find(node,'t:item:leaf').props.stateValues.selected, true);
}
const cases = [
  [{}, [undefined,undefined,undefined,'@mounted.1.select:select',undefined,undefined,'@mounted.1.toggle:toggle']],
  [{selectAction:'@mounted.2.select:',toggleAction:'@mounted.2.toggle:'}, [
    '@mounted.2.select:branch','@mounted.2.toggle:branch','@mounted.2.select:leaf',
    '@mounted.1.select:select','@mounted.2.toggle:select','@mounted.2.select:toggle','@mounted.1.toggle:toggle']],
  [{disabled:true,selectAction:'s:',toggleAction:'t:'}, Array(7).fill(undefined)],
  [{readOnly:true,selectAction:'s:',toggleAction:'t:'}, Array(7).fill(undefined)],
];
let checks = 0;
for (const [opts,expected] of cases) { checkActions(render(opts),expected); checks++; }
for (const field of ['selectAction','toggleAction']) for (const value of [null,0,'','  ']) {
  assert.throws(() => render({[field]:value}), TypeError); checks++;
}
assert.throws(() => ui.modify(find(render(),'t:item:leaf'), n => ({...n,events:{click:'unauthorized'}})), TypeError);
checks++;
console.log(`tree action admission: ${checks} cases`);
