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
globalThis.ui = ui; // Existing Spectrum foundation still consumes the legacy global.
const { menu } = await import(new URL('menu.js', api));
const { SpectrumMenu } = await import(new URL('kits/adobe/spectrum2/menu.js', api));
const { SpectrumActionMenu } = await import(new URL('kits/adobe/spectrum2/action-menu.js', api));

// BEGIN FIXTURE
let checks = 0;
function ok(value, label) { assert(value, label); checks++; }
function bad(fn) { assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError); checks++; }
function all(n) { return [n, ...n.children.flatMap(all)]; }
function find(n, key) { return all(n).find(child => child.key === key); }
function passive(n) {
  for (const child of all(n)) ok(child.props.interactive === false && child.props.pointerEvents === 'none' &&
    Object.keys(child.events).length === 0, 'passive ' + child.key);
}
const items = Object.freeze([
  Object.freeze({ id: 'section', type: 'header', label: 'Document' }),
  Object.freeze({ id: 'rename', label: 'Rename', shortcut: 'F2', onClick: 'rename' }),
  Object.freeze({ id: 'duplicate', label: 'Duplicate', shortcut: 'Ctrl+D', onClick: 'duplicate' }),
  Object.freeze({ id: 'separator', type: 'separator' }),
  Object.freeze({ id: 'share', label: 'Share', onClick: 'share' }),
  Object.freeze({ id: 'export', label: 'Export', disabled: true }),
  Object.freeze({ id: 'locked', label: 'Locked', readOnly: true, onClick: 'locked' }),
  Object.freeze({ id: 'unavailable', label: 'Unavailable' }),
]);
for (const selectionMode of ['none', 'single', 'multiple']) {
  const selectedKeys = selectionMode === 'none' ? [] : selectionMode === 'single' ? ['share'] : ['share', 'export', 'offscreen'];
  for (const focusKey of [null, 'missing', ...items.map(item => item.id)]) {
    for (const disabled of [false, true]) for (const readOnly of [false, true]) {
      const rows = menu.project(items, { selectionMode, selectedKeys, focusKey, disabled, readOnly });
      ok(Object.isFrozen(rows) && rows.every(Object.isFrozen), 'immutable projection');
      for (const [i, row] of rows.entries()) {
        const item = items[i], structural = item.type !== undefined;
        const blocked = structural || disabled || readOnly || !!item.disabled || !!item.readOnly || item.onClick === undefined;
        ok(row.item === item && row.key === item.id && row.kind === (item.type ?? 'item'), 'identity');
        ok(row.blocked === blocked && row.action === (blocked ? null : item.onClick), 'admission');
        ok(row.selected === selectedKeys.includes(item.id), 'selection');
        ok(row.focused === (!blocked && focusKey === item.id), 'published cursor');
      }
    }
  }
}
const typed = menu.project([{ id: 1, onClick: 'number' }, { id: 1n, onClick: 'bigint' }, { id: '1', onClick: 'string' }],
  { selectionMode: 'single', selectedKeys: [1n], focusKey: '1' });
ok(typed[0].key === 1 && typed[1].key === 1n && typed[2].key === '1', 'typed keys');
ok(typed[1].selected && typed[2].focused && !typed[2].selected, 'focus independent from selection');
for (const rows of [[items[0], items[0]], [items[0], { id: 'section', onClick: 'duplicate' }], [,{id:'x'}],
  [{id:'x',type:'unknown'}], [{id:'x',type:'header',onClick:'x'}], [{id:'x',type:'separator',disabled:true}],
  [{id:1.5}], [{id:'x',onClick:''}], null]) bad(() => menu.project(rows));
for (const options of [{focusKey:1.2}, {selectionMode:'single',selectedKeys:['rename','share']},
  {selectionMode:'single',selectedKeys:['section']}, {selectedKeys:['share']}, {unknown:true}, {disabled:'false'}]) {
  bad(() => menu.project(items, options));
}
const opening = menu.opening(264, 201, { side:'top', gap:4, minAnchorWidth:true });
ok(Object.isFrozen(opening) && Object.keys(opening).length === 13 && opening.mode === 'non-modal', 'native declaration');
ok(opening.width === 264 && opening.height === 201 && opening.side === 'top' && opening.gap === 4 && opening.minAnchorWidth, 'opening options');
for (const options of [{mode:'modal'},{mode:'non-modal'},{width:1},{height:1},{side:'bad'},{extra:true},{gap:-1},
  {escape:undefined}, {get gap(){return 4;}}, Object.defineProperty({},'gap',{value:4}), {[Symbol('x')]:1}]) {
  bad(() => menu.opening(264,201,options));
}
for (const n of [0,-1,Infinity,NaN,1e50,1e-50,'264']) bad(() => menu.opening(n,201));
for (const width of [190,264,480]) for (const selectionMode of ['none','multiple']) for (const disabled of [false,true])
for (const readOnly of [false,true]) for (const reducedMotion of [false,true]) {
  const props = {key:'m',items,width,selectionMode,selectedIds:selectionMode==='none'?[]:['share','export'],
    focusIndex:1,disabled,readOnly,reducedMotion};
  const root = SpectrumMenu.render(props), flow = find(root,'m:rows');
  ok(root.style.height === SpectrumMenu.height(props) && root.style.width === width, 'measure');
  const opening = SpectrumMenu.opening(props, {gap:4});
  ok(opening.width === width && opening.height === root.style.height, 'identical declaration and measured size');
  ok(flow.type === 'column' && flow.children.length === items.length, 'native flow');
  ok(flow.children.reduce((sum,n)=>sum+n.style.height,0) === root.style.height-16, 'flow allocation');
  for (const [i,item] of items.entries()) {
    const child = flow.children[i];
    if (item.type) { passive(child); continue; }
    const blocked = disabled || readOnly || !!item.disabled || !!item.readOnly || !item.onClick;
    ok(child.key === 'm:item:' + item.id && child.type === 'button' && child.style.position === undefined, 'raw native key');
    ok(child.props.disabled === blocked && child.events.click === (blocked ? undefined : item.onClick), 'action fence');
    ok(child.props.stateValues.selected === props.selectedIds.includes(item.id), 'actual selection');
    ok(!!find(child,child.key+':check') === props.selectedIds.includes(item.id), 'check presentation');
    for (const decoration of child.children) passive(decoration);
    if (item.shortcut) {
      const label = find(child,child.key+':label'), shortcut = find(child,child.key+':shortcut');
      // Text layout is authored via class tokens by the existing Spectrum skin.
      ok(label.key !== shortcut.key && label.props.text === item.label && shortcut.props.text === item.shortcut, 'independent slots');
    }
    if (reducedMotion) ok(child.props.stateMotions.hover.durationMs === 0, 'reduced motion');
  }
  const focus = find(root,'m:item:rename:state');
  ok(focus.props.fillReactive.alphaBase === (disabled||readOnly?0:.09), 'legacy index cursor');
  ok(!find(root,'m:item:rename').props.stateValues.selected, 'cursor is not selection');
  const moved = SpectrumMenu.render({...props,items:items.slice().reverse(),focusKey:'rename'});
  ok(find(moved,'m:item:rename').key === find(root,'m:item:rename').key, 'reorder identity');
  bad(() => ui.modify(root,node=>({...node,children:[]})));
  bad(() => ui.modify(find(root,'m:item:rename'),node=>({...node,events:{click:'unauthorized'}})));
}
const empty = SpectrumMenu.render({key:'empty'});
ok(empty.style.height === 16 && find(empty,'empty:rows').children.length === 0, 'empty menu');
bad(() => SpectrumMenu.render({items:[{id:1}]}));
for (const open of [false,true]) for (const disabled of [false,true]) for (const readOnly of [false,true]) for (const onClick of [undefined,'open']) {
  const node = SpectrumActionMenu.render({key:'s2:action-menu',open,disabled,readOnly,onClick,reducedMotion:true});
  const blocked = disabled || readOnly || !onClick;
  ok(node.key === 's2:action-menu' && node.props.disabled === blocked, 'trigger identity/admission');
  ok(node.props.stateValues.selected === open && node.props.stateValues.expanded === open, 'owner open state');
  ok(node.events.click === (blocked?undefined:onClick), 'trigger action');
  ok(node.props.stateMotions.hover.durationMs === 0, 'trigger reduced motion');
  for (const child of node.children) passive(child);
  bad(() => ui.modify(node,n=>({...n,events:{click:'new'}})));
}
bad(() => SpectrumActionMenu.render({open:'true'}));
// END FIXTURE
console.log('menu authoring: ' + checks + ' checks passed');
