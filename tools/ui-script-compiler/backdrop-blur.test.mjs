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
const { backdropBlur } = await import(new URL('backdrop-blur.js', api));
const options = {brightness:.7,opacity:.6,mask:{from:0,to:1,angle:45}};
const blur = backdropBlur.modifier(12,options);
options.mask.to = 0;
const node = ui.panel({key:'box',meta:{keep:true},children:[ui.text('label')]});
const result = ui.modify(node,blur);
assert.equal(result.key,node.key);
assert.equal(result.type,node.type);
assert.equal(result.children,node.children);
assert.equal(result.events,node.events);
assert.equal(result.style,node.style);
assert.equal(result.meta.keep,true);
assert.deepEqual(result.meta.backdropBlur,{radius:12,brightness:Math.fround(.7),opacity:Math.fround(.6),mask:{from:0,to:1,angle:45}});
assert.ok(Object.isFrozen(result.meta.backdropBlur));
assert.ok(Object.isFrozen(result.meta.backdropBlur.mask));
assert.equal(node.meta.backdropBlur,undefined);
assert.equal(result.props.backdropBlur,undefined);
assert.throws(()=>ui.modify(result,blur),TypeError);
assert.throws(()=>ui.modify(ui.text('label'),blur),TypeError);
assert.throws(()=>ui.modify(ui.panel({style:{liquidGlass:true}}),blur),TypeError);
assert.throws(()=>ui.modify(ui.panel({props:{blurMask:{}}}),blur),TypeError);
assert.deepEqual(ui.modify(node,backdropBlur.modifier(0)).meta.backdropBlur,{radius:0,brightness:1,opacity:1,mask:null});
for(const radius of [-1,NaN,Infinity,1e100,1e-100,'12',null]) assert.throws(()=>backdropBlur.modifier(radius),RangeError);
for(const invalid of [{quality:4},{source:'captured'},{mask:{from:0,to:1,offset:2}},{mask:null},{[Symbol('extra')]:1}])
  assert.throws(()=>backdropBlur.modifier(8,invalid),TypeError);
for(const invalid of [{opacity:1.1},{brightness:-1},{mask:{from:-1,to:1}},{mask:{from:0,to:1,angle:NaN}}])
  assert.throws(()=>backdropBlur.modifier(8,invalid),RangeError);
let reads=0;
assert.throws(()=>backdropBlur.modifier(8,{get opacity(){reads++;return 1;}}),TypeError);
assert.equal(reads,0);
const Card=ui.component('BlurCard',{},(_props,scope)=>ui.panel({key:scope.key}));
const card=Card({key:'card',modifiers:[blur]});
assert.equal(card.meta.backdropBlur,result.meta.backdropBlur);
console.log('owner-bound backdrop blur authoring fixtures');
