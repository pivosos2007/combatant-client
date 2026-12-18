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
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { choice } = await import(new URL('choice.js', api));
const { collection } = await import(new URL('collection.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));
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
// Full keys use native blankness; raw data keys retain the collection grammar.
for (const key of ['\u00a0', '\u2007', '\u202f', '\ufeff']) {
  assert.equal(nav.selectionView({generation:1,revision:0,key}).key, key);
  assert.equal(collection.isKey(key), false);
}
for (const key of ['\u001c', '\u001f ', '\u2003']) {
  assert.throws(() => nav.selectionView({generation:1,revision:0,key}), TypeError);
}
let getters = 0;
const badView = {generation:1, revision:0, get key(){getters++;return 'x';}};
assert.throws(() => nav.selectionView(badView), TypeError);
assert.equal(getters, 0);
const tracked = renderTracked(ctx => nav.selectionView(ctx.props.view), {props:{view}});
assert.deepEqual(tracked.tree, view);
for (const field of ['generation','revision','key']) {
  assert.ok(tracked.dependencies.some(([kind,path]) => kind === 'value' && path.join('.') === `props.view.${field}`));
}

// A full native selection key projects onto the same exact direct row as the index,
// including equal-looking but different Number, BigInt and string data keys.
const id = 'native:choice:界😀';
const definition = {present:p=>({children:String(p.item.id)})};
const Single = choice.virtual(id, 'single', definition);
const Multiple = choice.virtual(id + ':multiple', 'multiple', definition);
const items = [{id:1,onClick:'num'}, {id:1n,onClick:'big'}, {id:'1',onClick:'str'},
  {id:9007199254740993n,onClick:'large',disabled:true}];
const snapshot = key => ({generation:9007199254740993n, revision:0, key});
const props = {key:'owner',items};
const states = node => node.children.map(row=>row.children[0].props.stateValues.selected);
const selected = Single({...props,selectionView:snapshot(collection.virtualKey(id,1n))});
assert.deepEqual(states(selected), [false,true,false,false]);
assert.equal(selected.children[1].children[0].events.click, 'big');
assert.equal(selected.children[1].key, collection.virtualKey(id,1n));
assert.deepEqual(states(Single({...props,selected:1})), [true,false,false,false]);
assert.deepEqual(states(Single({...props,selectionView:null})), [false,false,false,false]);
assert.deepEqual(states(Single({...props,selectionView:snapshot(null)})), [false,false,false,false]);
assert.deepEqual(states(Single({...props,selectionView:snapshot(collection.virtualKey(id,2n))})), [false,false,false,false]);
assert.deepEqual(states(Single({...props,selectionView:snapshot(collection.virtualKey('foreign',1n))})), [false,false,false,false]);
const locked = Single({...props,readOnly:true,selectionView:snapshot(collection.virtualKey(id,9007199254740993n))});
assert.deepEqual(states(locked), [false,false,false,true]);
assert.equal(locked.children[3].children[0].props.disabled, true);
assert.equal(locked.children[3].children[0].events.click, 'large');
const reordered = Single({...props,items:items.slice().reverse(),selectionView:snapshot(collection.virtualKey(id,1n))});
assert.deepEqual(states(reordered), [false,false,true,false]);
assert.equal(reordered.children[2].key, selected.children[1].key);
assert.equal(reordered.children[2].children[0].key, selected.children[1].children[0].key);
assert.equal(Single({key:'owner',items:[],selectionView:null}).children.length, 0);
assert.throws(()=>Single({...props,selected:1,selectionView:snapshot(null)}), TypeError);
assert.throws(()=>Single(props), TypeError);
assert.throws(()=>Single({...props,selectionView:{generation:0,revision:0,key:null}}), TypeError);
assert.throws(()=>Multiple({...props,selectionView:snapshot(null)}), TypeError);
assert.deepEqual(states(Multiple({...props,selected:[1,1n]})), [true,true,false,false]);
console.log('virtual navigation detached contracts: PASS');
