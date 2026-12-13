/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { settings } from '../../src/main/resources/assets/combatant/ui/api/settings.js';
import { renderTracked } from '../../src/main/resources/assets/combatant/ui/api/dependency_tracking.js';

let checks = 0;
function eq(a, b) { assert.deepEqual(a, b); checks++; }
function bad(fn) { assert.throws(fn, TypeError); checks++; }
function view(value, revision = 0, patch = {}) {
  return Object.freeze({ revision, committed: value, display: value, editing: false, writable: true,
    canIncrement: true, canDecrement: true, ...patch });
}
for (const [kind, samples] of Object.entries({ int: [-2147483648, 0, 2147483647],
  float: [-0, Math.fround(0.1), Math.fround(2 ** -149)], double: [-0, 0.1, Number.MAX_VALUE] })) {
  eq(settings.stepper(kind, null, 'inc', 'dec'), null);
  for (const value of samples) {
    const v = view(value, 9007199254740993n);
    eq(settings.stepper(kind, v, 'inc', 'dec', 2), {value, disabled:false, readOnly:false,
      canIncrement:true, canDecrement:true, onIncrement:'@mounted.2.inc:9007199254740993',
      onDecrement:'@mounted.2.dec:9007199254740993'});
    eq(settings.stepper(kind, view(value, 0, {canIncrement:false}), 'inc','dec').canIncrement,false);
    eq(settings.stepper(kind, view(value, 0, {canDecrement:false}), 'inc','dec').canDecrement,false);
  }
}
const readonly = view(2, 1, {writable:false,canIncrement:false,canDecrement:false});
eq(settings.stepper('int',readonly,'inc','dec'), {value:2,disabled:false,readOnly:true,
  canIncrement:false,canDecrement:false,onIncrement:'@mounted.inc:1',onDecrement:'@mounted.dec:1'});
const draft = view(2, 1, {display:7,editing:true,canIncrement:false,canDecrement:false});
eq(settings.stepper('int',draft,'inc','dec').value,7);
eq(settings.stepper('int',draft,'inc','dec').disabled,true);
for (const patch of [{editing:true},{writable:false},{canIncrement:undefined},{canDecrement:1}])
  bad(()=>settings.stepper('int',view(2,0,patch),'inc','dec'));
for (const kind of ['long','string','boolean','constructor']) bad(()=>settings.stepper(kind,null,'inc','dec'));
for (const value of [NaN,Infinity,0.5,2**31,1n]) bad(()=>settings.stepper('int',view(value),'inc','dec'));
bad(()=>settings.stepper('double',view(1),'inc','inc'));
bad(()=>settings.stepper('double',view(1),'inc','bad.name'));
const result=renderTracked(ctx=>settings.stepper('int',ctx.props.view,'inc','dec'),{props:{view:view(3),other:1}});
eq(result.tree.value,3);
eq(result.dependencies.some(d=>d[1].join('.')==='props.view.canIncrement'),true);
eq(result.dependencies.some(d=>d[1].join('.')==='props.view.revision'),true);
eq(result.dependencies.some(d=>d[0]==='keys'||d[1].join('.')==='props.other'),false);
const skipped=renderTracked(ctx=>ctx.props.visible?settings.stepper('int',ctx.props.view,'inc','dec'):null,
  {props:{visible:false,view:view(3)}});
eq(skipped.tree,null);eq(skipped.dependencies,[['value',['props','visible']]]);
console.log(`numeric stepper readers: ${checks} assertions`);

if (!process.argv.includes('--readers-only')) {
  const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
  globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
  globalThis.__combatant_ui_validation = process.argv.includes('--strict');
  const { ui } = await import(new URL('ui.js', api));
  const { stepper } = await import(new URL('stepper.js', api));
  const Stepper = stepper.define('Numeric', {
    presentValue: props => ui.text({text:String(props.value)}),
    presentStep: props => ({children:ui.text({text:props.direction})}),
  });
  const Binding = ui.component('Binding', {}, props => {
    const p = settings.stepper('int', props.view, 'inc', 'dec', 2);
    return p === null ? ui.panel({interactive:false}) : Stepper({key:'number', ...p});
  });
  const start = checks;
  const empty = Binding({key:'binding', view:null});
  eq(empty.key,'@component:7:Binding:7:binding:');
  const tree = Binding({key:'binding',view:view(2)});
  eq(tree.key,empty.key+'@component:7:Numeric:6:number:');
  eq(tree.children.length,3);
  eq(tree.children[0].events.click,'@mounted.2.dec:0');
  eq(tree.children[2].events.click,'@mounted.2.inc:0');
  eq(tree.children[0].props.disabled,false);
  eq(tree.children[2].props.disabled,false);
  eq(tree.children[1].props.text,'2');
  eq(tree.children[0].key,'@component:21:@stepper:step:Numeric:9:decrement:');
  eq(tree.children[2].key,'@component:21:@stepper:step:Numeric:9:increment:');
  for (const patch of [{canIncrement:false},{canDecrement:false},
    {writable:false,canIncrement:false,canDecrement:false},
    {editing:true,display:1,canIncrement:false,canDecrement:false}]) {
    const next = Binding({key:'binding',view:view(2,1n,patch)});
    eq(next.key,tree.key);
    eq(next.children[0].key,tree.children[0].key);
    eq(next.children[2].key,tree.children[2].key);
    eq(next.children[0].props.disabled,patch.canDecrement===false);
    eq(next.children[2].props.disabled,patch.canIncrement===false);
    eq(next.children[0].events.click,'@mounted.2.dec:1');
    eq(next.children[2].events.click,'@mounted.2.inc:1');
  }
  console.log(`numeric stepper presentation: ${checks-start} assertions`);
}
