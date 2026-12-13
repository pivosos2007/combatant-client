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
const { ui } = await import(new URL('ui.js', api));
const { presentation } = await import(new URL('presentation.js', api));
const kit = new URL('kits/adobe/spectrum2/', api);
const { SpectrumBadge } = await import(new URL('badge.js', kit));
const { SpectrumStatusLight } = await import(new URL('status-light.js', kit));
const { SpectrumTag } = await import(new URL('tag.js', kit));
const { SpectrumLabeledValue } = await import(new URL('labeled-value.js', kit));

function passive(node) {
  assert.equal(node.props.interactive, false);
  assert.equal(node.props.pointerEvents, 'none');
  assert.deepEqual(Object.keys(node.events), []);
  for (const child of node.children) passive(child);
}
const Label = presentation.defineLabel('test', {styles:{root:{gap:3},content:{width:20}}});
const first = Label({key:'x',children:'text',slots:{leading:ui.text('a'),trailing:ui.text('b')}});
assert.equal(first.type,'panel');
assert.equal(first.style.flexDirection,'row');
assert.equal(first.style.gap,3);
assert.deepEqual(first.children.map(n=>n.key),['leading','content','trailing']);
passive(first);
const changed = Label({key:'x',children:'different',style:{flexDirection:'column'},regionStyles:{content:{width:32}}});
assert.equal(changed.key,first.key);
assert.equal(changed.children[0].key,'content');
assert.equal(changed.style.flexDirection,'column');
assert.equal(changed.children[0].style.width,32);
assert.throws(()=>Label({children:ui.button({onClick:'click'})}),TypeError);
assert.throws(()=>Label({slots:{actions:ui.text('x')}}),TypeError);
assert.throws(()=>Label({regionStyles:{root:{width:2}}}),TypeError);
assert.throws(()=>ui.modify(first,n=>({...n,props:{...n.props,interactive:true}})),TypeError);
assert.throws(()=>ui.modify(first,n=>({...n,children:[]})),TypeError);
assert.throws(()=>ui.modify(first,n=>({...n,children:n.children.map((c,i)=>i===1?{...c,children:[ui.button({onClick:'x'})]}:c)})),TypeError);
assert.equal(ui.modify(first,ui.styleModifier({width:42})).style.width,42);
const other=Label({key:'other',children:'another instance'});
assert.notEqual(first.key,other.key);
assert.equal(first.children[1].children[0].props.text,'text');

for (const fillStyle of ['bold','subtle','outline']) {
  const node=SpectrumBadge.render({key:'badge',label:'漢字🙂',fillStyle,variant:'positive'});
  passive(node);
  assert.equal(node.key,'badge');
  assert.equal(node.style.width,'fit');
  assert.equal(node.children[0].style.width,'fit');
  assert.equal(node.children[0].children[0].children[0].props.text,'漢字🙂');
}
const fixed=SpectrumBadge.render({key:'fixed',width:100,fillStyle:'outline'});
passive(fixed);
assert.equal(fixed.style.width,100);
assert.equal(fixed.children[0].style.width,'fill');
assert.ok(fixed.children[0].style.borderColor!==undefined);
// Gallery placement replaces the outer root style. Inner flow and paint remain authored.
const placed={...fixed,style:ui.absolute(24,18,100,24)};
assert.equal(placed.children[0].style.flexDirection,'row');
assert.ok(placed.children[0].style.borderColor!==undefined);
const status=SpectrumStatusLight.render({key:'status',variant:'positive',label:'OK'});
passive(status);
assert.deepEqual(status.children[0].children.map(n=>n.key),['leading','content']);
const tag=SpectrumTag.render({key:'tag',label:'日本語'});
passive(tag);
assert.equal(tag.children[0].style.borderRadius,6);
const vertical=SpectrumLabeledValue.render({key:'pair',width:300});
const horizontal=SpectrumLabeledValue.render({key:'pair',width:300,orientation:'horizontal'});
passive(vertical);passive(horizontal);
assert.equal(vertical.children[0].key,horizontal.children[0].key);
assert.equal(vertical.children[0].style.flexDirection,'column');
assert.equal(horizontal.children[0].style.flexDirection,'row');
assert.deepEqual(vertical.children[0].children.map(n=>n.key),['leading','content']);
assert.deepEqual(horizontal.children[0].children.map(n=>n.key),['leading','content']);
console.log('Label presentation: '+(globalThis.__combatant_ui_validation?'strict':'release')+' OK');
