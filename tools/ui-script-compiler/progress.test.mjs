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
// SpectrumFoundation uses the existing legacy bootstrap binding.
globalThis.ui = ui;
const { progress } = await import(new URL('progress.js', api));
const { SpectrumProgressBar } = await import(new URL('kits/adobe/spectrum2/progress-bar.js', api));
const { SpectrumProgressCircle } = await import(new URL('kits/adobe/spectrum2/progress-circle.js', api));
const { SpectrumMeter } = await import(new URL('kits/adobe/spectrum2/meter.js', api));
const { SpectrumSkeleton } = await import(new URL('kits/adobe/spectrum2/skeleton.js', api));

function find(node, key) {
  if (node.key === key) return node;
  for (const child of node.children) {
    const found = find(child, key);
    if (found) return found;
  }
}
function passive(node) {
  assert.equal(node.props.interactive, false);
  assert.equal(node.props.pointerEvents, 'none');
  assert.equal(Object.keys(node.events).length, 0);
  for (const child of node.children) passive(child);
}
const signature = node => [node.type, node.key, node.children.map(signature)];
for (const [value,min,max,fraction] of [[-1,0,100,0],[150,0,100,1],
  [0,-Number.MAX_VALUE,Number.MAX_VALUE,.5],[9,5,5,0],[5,0,10,.5]]) {
  const view = progress.project(value,min,max);
  assert.equal(view.mode,'determinate');
  assert.equal(view.fraction,fraction);
  assert.ok(Object.isFrozen(view));
}
assert.deepEqual(progress.project(null),{mode:'indeterminate',value:null,fraction:null});
for (const fn of [() => progress.project(NaN), () => progress.project('2'),
  () => progress.project(null,1,0), () => progress.project(null,0,Infinity),
  () => progress.surface({key:'x',width:0,height:1}),
  () => progress.surface({key:'x',width:1,height:1,children:ui.button({onClick:'x'})})]) {
  assert.throws(fn);
}
const linear = {key:'p',width:100,height:6,track:'#123456',fill:'#abcdef'};
const radial = {key:'p',size:40,thickness:4,track:'#123456',fill:'#abcdef'};
const l0 = progress.linear({...linear,fraction:0});
const r0 = progress.radial({...radial,fraction:0});
for (const fraction of [0,.25,.5,1,null]) {
  const l = progress.linear({...linear,fraction}), r = progress.radial({...radial,fraction});
  passive(l); passive(r);
  assert.deepEqual(signature(l),signature(l0));
  assert.deepEqual(signature(r),signature(r0));
  assert.equal(l.children[1].style.width,100*(fraction??.25));
  assert.equal(r.children[1].props.stroke,fraction===0?'#00000000':'#FFABCDEF');
  assert.equal(r.children[1].props.endAngle-r.children[1].props.startAngle,fraction===null?78:fraction*360);
}
const segment = progress.linear({...linear,fraction:null,segment:{start:.25,end:.75}}).children[1];
assert.equal(segment.style.left,25);
assert.equal(segment.style.width,50);
const arc = progress.radial({...radial,fraction:null,sample:{startAngle:180,sweepAngle:0}}).children[1];
assert.equal(arc.props.stroke,'#00000000');
assert.equal(arc.props.fill,'#00000000');
for (const fn of [() => progress.linear({...linear,fraction:2}),
  () => progress.linear({...linear,fraction:0,segment:{start:0,end:1}}),
  () => progress.linear({...linear,fraction:null,segment:{start:.8,end:.2}}),
  () => progress.radial({...radial,fraction:null,sample:{startAngle:0,sweepAngle:361}}),
  () => progress.radial({...radial,thickness:40,fraction:0}),
  () => progress.radial({...radial,fraction:NaN}),
  () => ui.modify(l0,n=>({...n,children:[ui.button({onClick:'x'})]}))]) assert.throws(fn);
for (const size of ['S','M','L']) for (const value of [0,37,100]) {
  const b = SpectrumProgressBar.render({key:'b',width:150,value,size});
  const c = SpectrumProgressCircle.render({key:'c',value,size});
  passive(b); passive(c);
  assert.equal(find(b,'b:value').props.text,`${value}%`);
  assert.equal(find(b,'b:paint:fill').style.width,150*value/100);
  assert.equal(find(c,'c:value').props.startAngle,-90);
  assert.equal(find(c,'c:value').props.endAngle,-90+value/100*360);
}
assert.equal(find(SpectrumProgressBar.render({key:'b',indeterminate:true}),'b:value').props.text,'');
const spin = find(SpectrumProgressCircle.render({key:'c',indeterminate:true,phase:.25}),'c:value');
assert.equal(spin.props.startAngle,0);
assert.equal(spin.props.endAngle,120);
for (const variant of ['positive','notice','negative','informative']) {
  const m = SpectrumMeter.render({key:'m',variant,value:50,indeterminate:true});
  passive(m); assert.equal(find(m,'m:value').props.text,'50%');
}
for (const variant of ['text','rectangle','circle']) {
  const s = SpectrumSkeleton.render({key:'s',variant,width:100,lines:4});
  passive(s);
  if (variant === 'text') {
    assert.equal(s.children[0].style.flexDirection,'column');
    assert.equal(s.children[0].children.length,4);
    assert.equal(s.children[0].children[3].style.width,'64%');
  }
}
console.log(`Progress authoring: ${globalThis.__combatant_ui_validation?'strict':'release'} OK`);
