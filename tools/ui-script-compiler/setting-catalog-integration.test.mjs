/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { settings } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = true;
const { settingControl } = await import(new URL('setting-control.js', api));
const { ui } = await import(new URL('ui.js', api));
const { stepper } = await import(new URL('stepper.js', api));
const { control } = await import(new URL('control.js', api));
const Stepper = stepper.define('SettingStepper', {
  presentValue: props => ui.text({text:String(props.value)}),
  presentStep: props => ({children:ui.text({text:props.direction})}),
});
const Bound = settingControl.defineActions({}, (props, scope, action) =>
  Stepper({key:'body', value:props.value, canIncrement:true, canDecrement:true,
    onIncrement:action(2,'increment'), onDecrement:action(2,'decrement')}));
const tree = Bound({key:'size', value:3});
assert.ok(tree.key.startsWith('@component:21:SettingControlActions:4:size:'));
assert.equal(tree.props.interactive,false);
assert.equal(tree.children[0].events.click,'@mounted.2.settingEdit:decrement');
assert.equal(tree.children.at(-1).events.click,'@mounted.2.settingEdit:increment');
const Checkbox = control.defineButton('Member','checkbox',{present:()=>({children:[ui.text('label')]})});
const Group = settingControl.defineActions({}, (props, scope, action) => ui.row({key:scope.key,
  interactive:false, pointerEvents:'none', children:['a','b'].map(key=>{
    const member = settings.groupOption(props.state,key,action(1,key));
    if (!member) return null;
    const {access, ...button} = member;
    return Checkbox({key,...button});
  })}));
const state = {available:true, writable:true, editing:false, display:{a:true,b:false},
  optionAccess:{a:'WRITABLE',b:'MODEL_READ_ONLY'}};
const group = Group({key:'group',state});
assert.equal(group.children[0].events.click,'@mounted.1.settingEdit:a');
assert.equal(group.children[0].props.disabled,false);
assert.equal(group.children[1].props.disabled,true);
assert.equal(settings.groupOption(state,'unknown','@mounted.1.settingEdit:unknown'),null);
assert.equal(settings.read('boolean',{available:false,writable:false,editing:false}),null);
const proposal = settingControl.toggleOption({writable:true,editing:false,committed:{a:true,b:false},
  bindingId:9007199254740993n,sequence:2,revision:1,event:{type:'pointerClick',button:0,action:'@mounted.1.settingEdit:a'}},'a');
assert.deepEqual(proposal,['apply',9007199254740993n,2,1,'boolean-group',[['a',false],['b',false]]]);
assert.throws(()=>settingControl.action(1,'a\u0000'),TypeError);
assert.throws(()=>settingControl.action(256,'a'),RangeError);
assert.throws(()=>settingControl.action(1,'a '),TypeError);
console.log('setting catalog integration passed');
