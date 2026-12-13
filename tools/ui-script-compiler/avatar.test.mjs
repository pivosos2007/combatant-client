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
globalThis.ui = ui; // Legacy SpectrumFoundation consumer.
const { avatar } = await import(new URL('avatar.js', api));
const { assets } = await import(new URL('assets.js', api));
const { SpectrumAvatar: A } = await import(new URL('kits/adobe/spectrum2/avatar.js', api));
const { SpectrumAvatarGroup: G } = await import(new URL('kits/adobe/spectrum2/avatar-group.js', api));
function passive(node) {
  assert.equal(node.props.interactive, false);
  assert.equal(node.props.pointerEvents, 'none');
  assert.deepEqual(Object.keys(node.events), []);
  node.children.forEach(passive);
}
const surface = avatar.surface({ key: 'x', size: 32, background: ui.circle({ interactive: false }), content: ui.text('hi') });
passive(surface);
assert.throws(() => avatar.surface({ key: 'x', size: 1, content: ui.button({ onClick: 'x' }) }), TypeError);
assert.throws(() => ui.modify(surface, n => ({ ...n, children: [ui.button({ onClick: 'x' })] })), TypeError);
for (const size of [0, -1, NaN, Infinity, 1e50, '32']) assert.throws(() => avatar.surface({ key: 'x', size }), TypeError);
const Group = avatar.defineGroup('test', { renderMember: (i,k,s,c) => ui.text({ text: String(k)+c }),
  renderOverflow: n => ui.text('+'+n) });
const items = [{id:1},{id:1n},{id:'1'}];
const props = {key:'g',items,size:32,overlap:8,maxVisible:3,context:'!'};
const full = Group(props); passive(full);
const members = full.children[0].children;
assert.equal(new Set(members.map(x=>x.key)).size,3);
assert.equal(members[0].style.marginLeft,0);
assert.equal(members[1].style.marginLeft,-8);
const reorder = Group({...props,items:[items[2],items[0],items[1]]}).children[0].children;
assert.equal(reorder[0].key,members[2].key); assert.equal(reorder[1].key,members[0].key);
assert.equal(reorder[0].style.marginLeft,0);
for (let m=0;m<=3;m++) {
  const c=Group({...props,maxVisible:m}).children[0].children;
  assert.equal(c.length,m+(m<3?1:0));
  if(m<3)assert.equal(c[m].children[0].props.text,'+'+(3-m));
}
for(const patch of [{items:[{id:'a'},{id:'a'}],maxVisible:0},{items:[,]},{items:[{id:1.5}]},
  {maxVisible:-1},{maxVisible:1.5}])assert.throws(()=>Group({...props,...patch}),TypeError);
assert.throws(()=>Group({...props,overlap:32}),RangeError);
const request=assets.request('texture','original',32);
const meta={kind:'texture',id:'resolved',availability:'ready',intrinsicWidth:32,intrinsicHeight:32,
  generation:1n,revision:0,sampling:'linear',colorEncoding:'srgb'};
for(const availability of ['ready','pending','absent','failed']) {
  const n=A.render({key:'a',name:'Alex Chen',asset:{request,metadata:{...meta,availability}}});
  passive(n);assert.equal(n.children[1].type,availability==='ready'?'image':'text');
  assert.equal(availability==='ready'?n.children[1].props.asset:n.children[1].props.text,
    availability==='ready'?'original':'AC');
}
assert.equal(A.render({guest:true}).children[1].type,'svg');
const g=G.render({key:'g',items:[{id:'a',name:'Alex Chen'},{id:'b',name:'Bob Doe'},{id:'c',guest:true}],maxVisible:2,label:'Team'});
passive(g);assert.equal(g.children[0].children.length,4);
const [first,second]=g.children[0].children;
const changed=G.render({key:'g',items:[{id:'b',name:'Bob Doe'},{id:'a',name:'Alex Chen'}]});
assert.equal(changed.children[0].children[0].key,second.key);
assert.equal(changed.children[0].children[1].key,first.key);
assert.equal(changed.children[0].children[1].children[0].children[0].props.fill,first.children[0].children[0].props.fill);
console.log('Avatar authoring OK ('+(globalThis.__combatant_ui_validation?'strict':'release')+')');
