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
const { stepper } = await import(new URL('stepper.js', api));
const { navigation } = await import(new URL('navigation.js', api));

let checks = 0;
function eq(actual, expected) { assert.equal(actual, expected); checks++; }
function passive(node) {
  eq(node.props.interactive, false);
  eq(node.props.pointerEvents, 'none');
  eq(Object.keys(node.events).length, 0);
  for (const child of node.children) passive(child);
}

// Exhaust the finite flag space against the same node contract as UiStepper.render.
for (const arrangement of ['inline', 'stacked']) {
  const Stepper = stepper.define('Numeric', {
    arrangement,
    presentValue: props => ui.text({text: props.prefix + String(props.value)}),
    presentStep: props => ({children: ui.text({text: props.direction})}),
  });
  for (const value of [null, 7.5]) {
    for (let bits = 0; bits < 32; bits++) {
      const disabled = !!(bits & 1), readOnly = !!(bits & 2), reducedMotion = !!(bits & 4);
      const canIncrement = !!(bits & 8), canDecrement = !!(bits & 16);
      const root = Stepper({key: '界😀', value, disabled, readOnly, reducedMotion, canIncrement, canDecrement,
        onIncrement: '@mounted.1.inc:7', onDecrement: '@mounted.1.dec:7', prefix: 'v='});
      eq(root.type, 'row');
      eq(root.key, '@component:7:Numeric:3:界😀:');
      eq(root.props.interactive, false);
      eq(root.props.pointerEvents, 'none');
      eq(Object.keys(root.events).length, 0);
      let inc, dec, display;
      if (arrangement === 'inline') {
        eq(root.children.length, 3);
        [dec, display, inc] = root.children;
      } else {
        eq(root.children.length, 2);
        display = root.children[0];
        const group = root.children[1];
        eq(group.type, 'column');
        eq(group.key, 'steps');
        eq(group.props.interactive, false);
        eq(group.props.pointerEvents, 'none');
        eq(Object.keys(group.events).length, 0);
        eq(group.children.length, 2);
        [inc, dec] = group.children;
      }
      eq(display.props.text, 'v=' + String(value));
      passive(display);
      for (const [button, key, action, blocked] of [
        [inc, 'increment', '@mounted.1.inc:7', disabled || readOnly || !canIncrement],
        [dec, 'decrement', '@mounted.1.dec:7', disabled || readOnly || !canDecrement],
      ]) {
        eq(button.type, 'button');
        eq(button.key, '@component:21:@stepper:step:Numeric:9:' + key + ':');
        eq(button.events.click, action);
        eq(Object.keys(button.events).filter(k => button.events[k] != null).length, 1);
        eq(button.props.interactive, true);
        eq(button.props.disabled, blocked);
        eq(button.props.stateValues.disabled, blocked);
        eq(Object.keys(button.props.stateValues).length, 1);
        for (const child of button.children) passive(child);
        if (reducedMotion) {
          for (const signal of ['hover', 'press', 'focus', 'focusVisible', 'disabled']) {
            eq(button.props.stateMotions[signal].durationMs, 0);
          }
        }
      }
    }
  }
}
// Navigation is host-controlled. Its lazy content is an independent input subtree.
let contentCalls = 0;
const Disclosure = navigation.defineDisclosure('DisclosureContract', {
  presentHeader: props => ({children:ui.text(props.disclosure.title)}),
  presentContent: props => {
    contentCalls++;
    return ui.button({key:'body',interactive:true,onClick:props.contentAction});
  },
});
const disclosure = {key:'one',open:false,onToggle:'toggle',title:'Section',contentAction:'body'};
const closed = Disclosure(disclosure);
eq(contentCalls,0); eq(closed.children.length,1);
const opened = Disclosure({...disclosure,open:true,readOnly:true});
eq(contentCalls,1); eq(opened.children.length,2);
eq(opened.children[0].key,closed.children[0].key);
eq(opened.children[0].props.disabled,true);
eq(opened.children[0].props.stateValues.selected,true);
eq(opened.children[1].events.click,'body');
eq(opened.children[1].props.interactive,true);
eq(ui.modify(opened,ui.styleModifier({width:140})).children[1],opened.children[1]);
assert.throws(()=>ui.modify(Disclosure({...disclosure,open:true}),n=>{
  n.children[0].events.click='foreign'; return n;
}),TypeError);
assert.throws(()=>ui.modify(Disclosure({...disclosure,open:true}),n=>{
  n.children[1]=ui.panel({key:n.children[1].key}); return n;
}),TypeError);

const items = [{id:1,onClick:'numeric'}, {id:1n,onClick:'wide'}, {id:'1',onClick:'text'}];
let panels = [];
const Tabs = navigation.defineTabs('TabsContract', {
  presentTab: props => ({children:ui.text(String(props.item.id))}),
  presentPanel: (item,snapshot) => {
    panels.push([item.id,snapshot.detail]);
    return ui.button({interactive:true,onClick:'panel'});
  },
});
const tabs = {key:'tabs',items,selected:1n,detail:'host',readOnly:true};
const first = Tabs(tabs);
eq(first.children.length,2);
eq(first.children[0].children[1].props.stateValues.selected,true);
eq(first.children[0].children[0].props.stateValues.selected,false);
eq(first.children[0].children[2].props.stateValues.selected,false);
eq(first.children[0].children[1].props.disabled,true);
eq(first.children[1].events.click,'panel');
assert.deepEqual(panels,[[1n,'host']]);
const moved = Tabs({...tabs,items:[items[1],items[2],items[0]]});
eq(moved.children[1].key,first.children[1].key);
eq(moved.children[0].children[0].key,first.children[0].children[1].key);
eq(moved.children[0].children[0].props.stateValues.selected,true);
const changed = Tabs({...tabs,selected:'1'});
assert.notEqual(changed.children[1].key,first.children[1].key);
eq(panels.length,3);
for (const selected of [null,2n]) eq(Tabs({...tabs,selected}).children.length,1);
eq(panels.length,3);
assert.throws(()=>Tabs({...tabs,items:[items[0],items[0]]}));
eq(panels.length,3);
assert.throws(()=>ui.modify(Tabs(tabs),n=>{
  n.children[0].children[1].events.click='foreign'; return n;
}),TypeError);
// A surface policy is attached to one retained native root, not an arbitrary
// shader reference. Same-root semantic composition is invalid even through a kit.
const { surfaceEffects } = await import(new URL('surface-effects.js', api));
const { control } = await import(new URL('control.js', api));
let surfaceCalls = 0;
const Surface = surfaceEffects.define({}, (_props, scope) => {
  surfaceCalls++;
  return ui.panel({key:scope.key,children:scope.children});
});
for (const key of [undefined,null,'',' ', 'a:b','a\n','é','x'.repeat(129)]) {
  assert.throws(()=>Surface({key}),TypeError);
}
eq(surfaceCalls,0);
assert.throws(()=>surfaceEffects.define({key:'default'},()=>ui.panel()),TypeError);
const single = Surface({key:'panel-1'});
eq(single.key,'@component:13:SurfaceEffect:7:panel-1:');
eq(Surface({key:'x'.repeat(128)}).type,'panel');
const direct = surfaceEffects.define({},()=>Surface({key:'inner'}));
assert.throws(()=>direct({key:'outer'}),/distinct native roots/);
assert.throws(()=>direct({key:'inner'}),/distinct native roots/);
const Kit = ui.component('Kit',{},()=>Surface({key:'inner'}));
const indirect = surfaceEffects.define({},()=>Kit({key:'kit'}));
assert.throws(()=>indirect({key:'outer'}),/distinct native roots/);
const separate = surfaceEffects.define({},()=>ui.panel({children:Surface({key:'inner'})}));
const nested = separate({key:'outer'});
eq(nested.key,'@component:13:SurfaceEffect:5:outer:');
eq(nested.children[0].key,'@component:13:SurfaceEffect:5:inner:');
// A local key can contain an encoded-looking string, which is not a type segment.
const Ordinary = ui.component('Ordinary',{},()=>ui.panel());
const encodedText = surfaceEffects.define({},()=>Ordinary({key:single.key}));
assert.ok(encodedText({key:'outer'}).key.includes('@component:8:Ordinary:'));
const Button = control.defineButton('SurfaceButton','action',{present:()=>({children:'label'})});
const EffectButton = surfaceEffects.define({},()=>Button({key:'button',onClick:'activate'}));
const actionRoot = EffectButton({key:'effect',modifiers:[ui.styleModifier({width:90})]});
eq(actionRoot.events.click,'activate'); eq(actionRoot.style.width,90);
assert.throws(()=>ui.modify(actionRoot,n=>({...n,events:{...n.events,click:'foreign'}})),TypeError);
// Navigation preserves borrowed snapshots and the content root's own guard.
const GuardedContent = control.defineButton('NavigationBody','action',{
  present:()=>({children:'body'}),
});
let headerSnapshot;
const GuardedDisclosure = navigation.defineDisclosure('GuardedDisclosure',{
  presentHeader: ({disclosure}) => {
    headerSnapshot = disclosure;
    eq(Object.isFrozen(disclosure),true);
    assert.throws(()=>{disclosure.contentAction='foreign';},TypeError);
    assert.throws(()=>{disclosure.modifiers=[];},TypeError);
    return {children:'header'};
  },
  presentContent: snapshot => {
    eq(snapshot,headerSnapshot);
    assert.throws(()=>{snapshot.open=false;},TypeError);
    return GuardedContent({key:'body',onClick:snapshot.contentAction});
  },
});
const disclosureInput = {...disclosure,open:true,readOnly:true};
const guardedDisclosure = GuardedDisclosure(disclosureInput);
eq(Object.isFrozen(disclosureInput),false);
eq(guardedDisclosure.children[0].props.disabled,true);
eq(guardedDisclosure.children[1].props.disabled,false);
eq(guardedDisclosure.children[1].events.click,'body');
const mutateContentRoute = node => {
  node.children[1].events.click='foreign';
  return node;
};
assert.throws(()=>ui.modify(GuardedDisclosure(disclosureInput),mutateContentRoute),TypeError);
assert.throws(()=>GuardedDisclosure({...disclosureInput,modifiers:[mutateContentRoute]}),TypeError);
const GuardedTabs = navigation.defineTabs('GuardedTabs',{
  presentTab: props => ({children:String(props.item.id)}),
  presentPanel: (item,snapshot) => {
    eq(Object.isFrozen(snapshot),true);
    assert.throws(()=>{snapshot.selected=null;},TypeError);
    assert.throws(()=>{snapshot.modifiers=[];},TypeError);
    return GuardedContent({key:'body',onClick:item.onClick});
  },
});
const guardedTabs = GuardedTabs(tabs);
eq(Object.isFrozen(tabs),false);
eq(guardedTabs.children[1].events.click,'wide');
eq(guardedTabs.children[1].props.disabled,false);
assert.throws(()=>ui.modify(GuardedTabs(tabs),mutateContentRoute),TypeError);
assert.throws(()=>GuardedTabs({...tabs,modifiers:[mutateContentRoute]}),TypeError);
eq(ui.modify(GuardedTabs(tabs),ui.styleModifier({width:140})).children[1].events.click,'wide');
console.log(`Value control contract: ${checks} assertions`);
