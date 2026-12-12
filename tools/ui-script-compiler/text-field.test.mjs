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
const {textField, searchField} = await import(new URL('text-field.js', api));
const Text = textField.define('Text', {present:(p,s)=>({children:[ui.text({text:p.text}),...s.children]})});
const Search = searchField.define('Search', {present:(p,s)=>({children:[ui.text({text:p.text}),...s.children]}), presentClear:()=>({children:'x'})});
let checks=0;
const eq=(a,b)=>{assert.deepEqual(a,b);checks++;};
const bad=f=>{assert.throws(f,TypeError);checks++;};
const base={key:'界😀',value:'old',text:'draft',onFocus:'@mounted.focus'};
const query={...base,onFocus:'@mounted.1.focus',onClear:'@mounted.1.clear',canClear:true};
let first;
for(const disabled of [false,true])for(const readOnly of [false,true])for(const reducedMotion of [false,true])
for(const canClear of [false,true])for(const text of ['', 'a\u0301', '😀', 'line\nnext']) {
  const root=Text({...base,text,disabled,readOnly,reducedMotion});
  eq(root.key,'@component:4:Text:3:界😀:');eq(root.type,'button');eq(root.events.click,base.onFocus);
  eq(root.props.disabled,disabled||readOnly);eq(root.children[0].props.text,text);eq(root.children[0].props.pointerEvents,'none');
  const search=Search({...query,text,disabled,readOnly,reducedMotion,canClear});
  const [focus,clear]=search.children;
  eq(search.type,'row');eq(search.props.interactive,false);eq(search.props.pointerEvents,'none');eq(Object.keys(search.events),[]);
  eq(search.children.length,2);eq(focus.type,'button');eq(clear.type,'button');
  eq(focus.events.click,query.onFocus);eq(clear.events.click,query.onClear);eq(focus.props.disabled,disabled||readOnly);
  eq(clear.props.disabled,disabled||readOnly||!canClear);eq(focus.children[0].props.text,text);
  const keys=[search.key,focus.key,clear.key];first??=keys;eq(keys,first);
  for(const button of [root,focus,clear]){
    for(const child of button.children){eq(child.props.interactive,false);eq(child.props.pointerEvents,'none');}
    if(reducedMotion)for(const signal of ['hover','press','focus','focusVisible','disabled'])eq(button.props.stateMotions[signal].durationMs,0);
  }
}
eq(ui.h(Text,base,ui.text({text:'slot'})).children[1].props.text,'slot');
eq(ui.h(Search,query,ui.text({text:'slot'})).children[0].children[1].props.text,'slot');
for(const patch of [{value:null},{text:1},{onFocus:''},{onClick:'bypass'},{disabled:1},{disabled:true,readOnly:null}]){
  bad(()=>Text({...base,...patch}));bad(()=>Search({...query,...patch}));
}
bad(()=>Search({...query,canClear:1}));bad(()=>Search({...query,onClear:''}));
bad(()=>Search({...query,modifiers:[n=>({...n,children:[n.children[0]]})]}));
bad(()=>Search({...query,modifiers:[n=>({...n,events:{click:'bypass'}})]}));
bad(()=>Text({...base,modifiers:[n=>({...n,events:{click:'bypass'}})]}));
const Nested=textField.define('bad',{present:()=>({children:ui.button({onClick:'bad'})})});bad(()=>Nested(base));
console.log(`text/search field checks: ${checks}`);
