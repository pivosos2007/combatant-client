/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
const base = new URL('../../src/main/resources/assets/combatant/ui/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('api/ui.contract.json',base),'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const {ui} = await import(new URL('api/ui.js',base));
globalThis.ui = ui;
const {buildTemplate} = await import(new URL('modules/clickgui/config_directory_setting.js',base));
const match = (root,key) => root.children.find(x=>x.type==='button' && (x.key===key || x.key.endsWith(':'+key+':')));
const initial = buildTemplate({props:{width:270,confirming:true,current:'D:/config'}});
let count = 0;
const test = fn => { fn(); count++; };
const eq = (a,b) => assert.equal(a,b);
const passive = n => { eq(n.props.interactive,false); eq(n.props.pointerEvents,'none'); n.children.forEach(passive); };
for(const busy of [false,true])for(const pending of [false,true])for(const confirming of [false,true])
for(const defaultActive of [false,true])for(const canCancel of [false,true]) {
  const root = buildTemplate({props:{width:270,busy,pending,confirming,defaultActive,canCancel,current:'D:/config',destination:'E:/config'}});
  const controls = [
    ['current-path','change',busy||pending,true],
    ['change-button','change',busy||pending,true],
    ['reset-button','restore',busy||pending||defaultActive,true],
    ['confirm','confirm',busy,confirming&&!pending],
    ['cancel','cancel',busy,confirming&&!pending],
    ['cancel-pending','cancel-pending',busy||!canCancel,pending],
  ];
  for(const [suffix,ref,disabled,visible] of controls) {
    const key='configdir:'+suffix, b=match(root,key);
    test(()=>eq(!!b,visible));
    if(!b)continue;
    test(()=>{eq(b.props.disabled,disabled);eq(b.props.stateValues.disabled,disabled);
      eq(b.events.click,'configdir:'+ref);eq(b.props.interactive,true);});
    test(()=>b.children.forEach(passive));
    test(()=>assert.throws(()=>ui.modify(b,x=>({...x,events:{click:'wrong'}})),TypeError));
    if(suffix!=='cancel-pending')test(()=>eq(b.key,match(initial,key).key));
  }
}
assert.equal(count,688);
console.log('Config directory semantic controls: '+count+' scenarios');
