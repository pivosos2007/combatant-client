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
  const Active = numberField.define('bad',{arrangement,presentValue:()=>({children:ui.button({onClick:'nested'})}),presentStep:()=>({})});
  bad(()=>Active(base));
}
console.log('Number field assertions:',checks);
