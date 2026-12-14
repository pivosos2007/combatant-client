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
const { SpectrumActionGroup } = await import(new URL('kits/adobe/spectrum2/action-group.js', api));
const { SpectrumButtonGroup } = await import(new URL('kits/adobe/spectrum2/button-group.js', api));
const { SpectrumToggleButtonGroup } = await import(new URL('kits/adobe/spectrum2/toggle-button-group.js', api));
let count = 0;
const test = fn => { fn(); count++; };
const bad = fn => assert.throws(fn, TypeError);
for (const Group of [SpectrumActionGroup, SpectrumButtonGroup, SpectrumToggleButtonGroup]) {
  for (const vertical of [false, true]) for (const disabled of [false, true]) {
    const props = {key:'g',width:220,orientation:vertical?'vertical':'horizontal',density:'compact',disabled,
      selectionMode:'multiple',selectedIds:['a'],items:[{id:'a',label:'Alpha',onClick:'owner:a'},
        {id:'b',label:'Beta',onClick:'owner:b',readOnly:true}]};
    const root = Group.render(props), [a,b] = root.children;
    test(() => {
      assert.equal(a.key,'g:item:a');
      assert.equal(a.events.click,disabled?undefined:'owner:a');
      assert.equal(a.props.disabled,disabled);
      assert.equal(b.events.click,undefined);
      assert.equal(b.props.disabled,true);
    });
    test(() => bad(() => ui.modify(root,n=>({...n,events:{click:'wrong'}}))));
    test(() => bad(() => ui.modify(root,n=>({...n,children:n.children.slice(1)}))));
    test(() => bad(() => ui.modify(a,n=>({...n,events:{click:'wrong'}}))));
    test(() => bad(() => ui.modify(b,n=>({...n,props:{...n.props,disabled:false}}))));
    test(() => bad(() => ui.modify(a,n=>({...n,props:{...n.props,stateValues:{...n.props.stateValues,selected:false}}}))));
    test(() => bad(() => ui.modify(a,n=>({...n,children:[ui.button({onClick:'wrong'}),...n.children]}))));
    test(() => assert.equal(ui.modify(a,ui.styleModifier({opacity:.5})).style.opacity,.5));
    test(() => assert.equal(Group.render({...props,width:120,items:props.items.slice().reverse()})
      .children.find(n=>n.key===a.key).key,a.key));
  }
}
console.log(`Spectrum group admission: ${count} scenarios`);
