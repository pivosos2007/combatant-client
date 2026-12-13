/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
const { virtualNavigation: nav } = await import(new URL('virtual-navigation.js', api));
const empty = nav.focusTarget();
assert.deepEqual(empty, { path: [] });
assert.equal(nav.focusTarget([]), empty);
assert.ok(Object.isFrozen(empty) && Object.isFrozen(empty.path));
const segments = [{ key: '按钮😀:exact', type: 'button' }, { key: '', type: 'input_text' }];
const target = nav.focusTarget(segments);
assert.deepEqual(target, { path: segments });
segments[0].key = 'changed'; segments.pop();
assert.equal(target.path[0].key, '按钮😀:exact');
assert.equal(target.path.length, 2);
assert.ok(Object.isFrozen(target.path[0]) && Object.isFrozen(target.path));
for (const type of globalThis.__combatant_ui_contract.nodeTypes) {
  assert.equal(nav.focusTarget([{ key: 'a', type }]).path[0].type, type);
}
assert.equal(nav.focusTarget(Array.from({ length: 32 }, () => ({ key: '', type: 'panel' }))).path.length, 32);
assert.throws(() => nav.focusTarget(Array(33).fill({key:'a',type:'button'})), RangeError);
for (const value of [null, {}, new Set(), Array(1), [null], [{key:'a',type:'BUTTON'}],
  [{key:1,type:'button'}], [{key:'a',type:'input-text'}], [{key:'a',type:'button',ordinal:0}],
  [Object.create({key:'a',type:'button'})], [Object.defineProperty({type:'button'},'key',{get(){throw Error('getter read');},enumerable:true})],
  Object.assign([{key:'a',type:'button'}],{extra:true})]) {
  assert.throws(() => nav.focusTarget(value), TypeError);
}
const accessor = [];
Object.defineProperty(accessor, '0', {get(){throw Error('array getter read');},enumerable:true});
assert.throws(() => nav.focusTarget(accessor), TypeError);
const receipt = { generation: 9007199254740993n, revision: 0, key: 'full:indexed:row' };
const view = nav.selectionView(receipt);
assert.deepEqual(view, receipt);
receipt.key = null;
assert.equal(view.key, 'full:indexed:row');
assert.ok(Object.isFrozen(view));
assert.deepEqual(nav.selectionView({generation:1,revision:0,key:null}), {generation:1,revision:0,key:null});
for (const value of [null, {}, {generation:0,revision:0,key:null}, {generation:0n,revision:0,key:null},
  {generation:1,revision:2**53,key:null}, {generation:1n<<63n,revision:0,key:null},
  {generation:1,revision:-(1n<<63n)-1n,key:null}, {generation:1,revision:0,key:4},
  {generation:1,revision:0,key:''}, {generation:1,revision:0,key:null,owner:{}}]) {
  assert.throws(() => nav.selectionView(value), TypeError);
}
console.log('virtual navigation detached contracts: PASS');
