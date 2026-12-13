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
const {ui} = await import(new URL('ui.js', api));
const {numberField, stepper} = await import(new URL('stepper.js', api));
let checks = 0;
const eq = (a,b) => {assert.deepEqual(a,b); checks++;};
const bad = f => {assert.throws(f, TypeError); checks++;};
const base = {key:'界😀', value:7.5, text:'1e-', onFocus:'@mounted.1.focus',
  onIncrement:'@mounted.1.inc', onDecrement:'@mounted.1.dec', canIncrement:true, canDecrement:false};
for (const arrangement of ['inline','stacked']) {
  const Field = numberField.define('Numeric', {arrangement,
    presentValue: (p,s) => ({children:[ui.text({text:p.text}), ...s.children]}),
    presentStep: p => ({children:ui.text({text:p.direction})})});
  const Display = stepper.define('Display', {arrangement,
    presentValue: p => ui.text({text:String(p.value)}), presentStep: p => ({children:ui.text({text:p.direction})})});
  const roots = [];
  for (const disabled of [false,true]) for (const readOnly of [false,true])
    for (const reducedMotion of [false,true]) for (const text of ['', '-', '1e-', '1,25', '−∞', '界😀']) {
      const p = {...base, disabled, readOnly, reducedMotion, text};
      const root = Field(p);
      const [dec,focus,inc] = arrangement === 'inline' ? root.children :
        [root.children[1].children[1],root.children[0],root.children[1].children[0]];
      eq(root.type,'row'); eq(root.props.interactive,false); eq(Object.keys(root.events).length,0);
      eq(focus.type,'button'); eq(focus.events.click,base.onFocus); eq(focus.props.disabled,disabled||readOnly);
      eq(focus.children[0].props.text,text); eq(focus.children[0].props.pointerEvents,'none');
      eq(inc.events.click,base.onIncrement); eq(inc.props.disabled,disabled||readOnly);
      eq(dec.events.click,base.onDecrement); eq(dec.props.disabled,true);
      if (reducedMotion) for (const button of [dec,focus,inc]) for (const signal of ['hover','press','focus','focusVisible','disabled'])
        eq(button.props.stateMotions[signal].durationMs,0);
      roots.push([root.key,dec.key,focus.key,inc.key]);
      const display = Display(p);
      const passive = display.children[arrangement==='inline'?1:0];
      eq(passive.type,'text'); eq(passive.props.interactive,false); eq(Object.keys(passive.events).length,0);
    }
  for (const keys of roots) eq(keys,roots[0]);
  const withSlot = ui.h(Field, base, ui.text({text:'slot'}));
  eq(withSlot.children[arrangement==='inline'?1:0].children[1].props.text,'slot');
  for (const patch of [{text:null},{text:1},{onFocus:''},{onFocus:null},{value:NaN},{value:1n},{disabled:1}])
    bad(()=>Field({...base,...patch}));
  for (const Component of [Field, Display]) {
    for (const name of ['onClick','onSecondaryClick','onAuxiliaryClick']) {
      for (const action of ['native.other',null]) bad(()=>Component({...base,[name]:action}));
      eq(Component({...base,[name]:undefined}).key,Component(base).key);
    }
  }
  // Composite modifiers must preserve both lexical owners and the passive layout shell.
  const owners = root => arrangement === 'inline' ? root.children :
    [root.children[1].children[1],root.children[0],root.children[1].children[0]];
  for (const Component of [Field, Display]) {
    const styleOnly = node => ({...node,class:'wide-number-field',children:[...node.children]});
    eq(Component({...base,modifiers:[styleOnly]}).class,'wide-number-field');
    const Wrapped = ui.component('OuterNumeric', {}, props => Component({ ...base }));
    for (const modifier of [
      node => ({...node,props:{...node.props,disabled:true}}),
      node => ({...node,props:{...node.props,stateValues:{disabled:true}}}),
      node => ({...node,events:{click:'native.other'}}),
      node => ({...node,children:node.children.slice().reverse()}),
      node => ({...node,children:node.children.map(child=>({...child}))}),
      node => { owners(node)[0].events.click = 'native.other'; return node; },
      node => { owners(node)[2].key += ':other'; return node; },
      node => { owners(node)[2].props.disabled = true; return node; },
      node => { owners(node)[2].props.stateSource = 'parent'; return node; },
    ]) {
      bad(()=>Component({...base,modifiers:[modifier]}));
      bad(()=>Wrapped({key:'outer',modifiers:[modifier]}));
    }
    if (arrangement === 'stacked') {
      for (const modifier of [
        node => {node.children[1].children.reverse();return node;},
        node => {node.children[1].props.disabled = true;return node;},
        node => {node.children[1].key = 'other';return node;},
      ]) bad(()=>Component({...base,modifiers:[modifier]}));
    }
  }
  bad(()=>Display({...base,modifiers:[node=>{owners(node)[1].events.click='native.other';return node;}]}));
  const MutatingPresentation = numberField.define('Mutation', {arrangement,
    presentStep: p => {p.stepper.onFocus='native.other'; return {};},
    presentValue: () => ({})});
  // The host focus reference was captured before either kit step rendered.
  eq(owners(MutatingPresentation({...base}))[1].events.click,base.onFocus);
  const Active = numberField.define('bad',{arrangement,presentValue:()=>({children:ui.button({onClick:'nested'})}),presentStep:()=>({})});
  bad(()=>Active(base));
}
console.log('Number field assertions:',checks);
