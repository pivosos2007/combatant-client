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
const { control } = await import(new URL('control.js', api));
const { interaction } = await import(new URL('interaction.js', api));
const eq = assert.equal;
const bad = fn => assert.throws(fn, error => error instanceof TypeError || error instanceof RangeError);

// A presentation runs before ui.component applies the caller's modifier sequence. Mutating
// the shared caller array or invocation props must not replace that sequence or root identity.
{
  const originalModifiers = [ui.styleModifier({width:81}), ui.styleModifier({height:22})];
  let calls = 0;
  const Guarded = control.defineButton('presentation-inputs', 'toggle', {
    present: (props, scope) => {
      calls++;
      assert(Object.isFrozen(props) && Object.isFrozen(scope));
      assert(Object.isFrozen(props.modifiers));
      assert.notStrictEqual(props.modifiers, originalModifiers);
      for (const mutate of [() => { props.onClick = 'injected'; },
        () => { props.disabled = true; }, () => { props.selected = false; },
        () => { props.modifiers = []; }, () => { props.modifiers.length = 0; },
        () => { props.modifiers[0] = n => n; }, () => { scope.key = 'injected'; },
        () => { scope.children = []; }, () => { scope.slots = {}; }]) bad(mutate);
      // A caller-owned alias is not frozen, but can no longer change this invocation.
      originalModifiers.length = 0;
      return {style:{width:10}, children:scope.slots.label};
    },
  });
  const input = {key:'owner', onClick:'activate', selected:true,
    slots:{label:ui.text('label')}, modifiers:originalModifiers};
  const root = Guarded(input);
  eq(calls,1);
  eq(root.style.width,81); eq(root.style.height,22);
  eq(root.events.click,'activate'); eq(root.props.disabled,false);
  eq(root.props.stateValues.selected,true);
  eq(root.children[0].props.text,'label');
  eq(Object.isFrozen(input),false); eq(Object.isFrozen(originalModifiers),false);
  eq(originalModifiers.length,0);
  // Invalid modifier entries are rejected before calling presentation, not through an accessor.
  let reads = 0;
  const getter = [];
  Object.defineProperty(getter,'0',{enumerable:true,get(){reads++;return n=>n;}});
  for (const modifiers of [getter, new Array(1), [null], {}]) {
    bad(()=>Guarded({...input,modifiers}));
  }
  eq(reads,0); eq(calls,1);
}

for (const kind of ['action', 'icon', 'toggle', 'checkbox', 'radio']) {
  const Button = control.defineButton('test:' + kind, kind, {
    motions: { hover: 60 }, present: () => ({ style: { width: 50 }, children: ui.text('label') }),
  });
  const input = {
    key: 'a', onClick: 'act', onSecondaryClick: 'sec', onAuxiliaryClick: 'aux', disabled: true,
    ...(['toggle', 'checkbox', 'radio'].includes(kind) ? { selected: true } : {}),
    ...(kind === 'checkbox' ? { indeterminate: true } : {}),
  };
  const node = Button(input);
  eq(node.events.click, 'act');
  eq(node.props.disabled, true);
  eq(node.children[0].props.pointerEvents, 'none');
  eq(node.children[0].props.interactive, false);
  const invalid = [
    n => ({ ...n, events: { ...n.events, click: 'other' } }),
    n => ({ ...n, events: { ...n.events, change: 'other' } }),
    n => ({ ...n, events: { ...n.events, secondaryClick: undefined } }),
    n => ({ ...n, props: { ...n.props, disabled: false } }),
    n => ({ ...n, props: { ...n.props, stateValues: { ...n.props.stateValues } } }),
    n => ({ ...n, props: { ...n.props, interactive: false } }),
    n => ({ ...n, props: { ...n.props, pointerEvents: 'none' } }),
    n => ({ ...n, props: { ...n.props, stateSource: 'parent' } }),
    n => ({ ...n, props: { ...n.props, stateMotions: {} } }),
    n => ({ ...n, onClick: 'other' }),
    n => ({ ...n, children: [ui.button({ onClick: 'other' })] }),
    n => ({ ...n, children: [ui.text('not passive')] }),
    n => ({ ...n, children: [{ ...n.children[0], onClick: 'other' }] }),
  ];
  const Outer = ui.component('outer', {}, () => Button(input));
  for (const modifier of invalid) {
    bad(() => Button({ ...input, modifiers: [modifier] }));
    bad(() => ui.modify(Button(input), modifier));
    bad(() => ui.modify(ui.styleModifier({ height: 30 })(Button(input)), modifier));
    bad(() => Outer({ key: 'b', modifiers: [modifier] }));
  }
  const styled = ui.modify(node, ui.styleModifier({ width: 100 }), ui.styleModifier({ height: 20 }));
  eq(styled.style.width, 100);
  eq(styled.style.height, 20);
  eq(styled.events, node.events);
  eq(styled.children, node.children);
  eq(styled.key, node.key);
  const visual = ui.modify(node, interaction.visual({ shadowColor: { base: '#FF000000', alphaTerms: { hover: 1 } } }));
  eq(visual.props.stateSource, 'self');
  eq(visual.props.stateValues, node.props.stateValues);
  const extra = ui.modify(node, n => ({ ...n, children: [...n.children, control.decoration(ui.text('extra'))] }));
  eq(extra.children.length, 2);
  const jsx = ui.h(Button, { ...input, modifiers: [ui.styleModifier({ width: 90 })] });
  eq(jsx.style.width, 90);
  eq(jsx.events.click, 'act');
  const clone = ui.modify(node, n => ({ ...n, props: { ...n.props }, events: { ...n.events } }));
  eq(clone.events.click, 'act');
  bad(() => ui.modify(clone, invalid[0]));
  bad(() => ui.modify(Button(input), n => { n.events.click = 'other'; return n; }));
}
const Plain = ui.component('plain', {}, () => ui.panel());
eq(Plain({ modifiers: [n => ({ ...n, props: { ...n.props, anything: 1 } })] }).props.anything, 1);
const NoOpt = control.defineButton('noopt', 'action', { present: () => ({ children: ui.text('ok') }) });
eq(NoOpt({ onClick: 'act', modifiers: [n => ({ ...n, props: { ...n.props, extra: 1 } })] }).props.extra, 1);
bad(() => control.defineButton('bad', 'action', {
  present: () => ({ children: { ...ui.text('bad'), onClick: 'act' } }),
})({ onClick: 'act' }));
console.log('Control modifier contract passed (' + (globalThis.__combatant_ui_validation ? 'strict' : 'release') + ').');

const { navigation } = await import(new URL('navigation.js', api));
let navigationChecks = 0;
const navEq = (a,b) => { eq(a,b); navigationChecks++; };
const navBad = fn => { bad(fn); navigationChecks++; };
let contentCalls = 0;
const Disclosure = navigation.defineDisclosure('disclosure-test', {
  presentHeader: p => ({children: p.disclosure.readOnly ? 'locked' : 'header'}),
  presentContent: () => { contentCalls++; return ui.button({key:'body',onClick:'bodyAction',disabled:false}); },
});
const disclosureBase = {key:'disclosure',open:true,onToggle:'toggle',onSecondaryClick:'secondary',onAuxiliaryClick:'auxiliary'};
const closed = Disclosure({...disclosureBase,open:false});
navEq(contentCalls,0); navEq(closed.children.length,1);
function assertShell(root) {
  navEq(root.props.interactive,false); navEq(root.props.pointerEvents,'none');
  navEq(Object.keys(root.events).length,0);
}
function assertContent(node) {
  navEq(node.events.click,'bodyAction'); navEq(node.props.disabled,false);
}
function rejectModifiers(Component, props, tabs) {
  const modifiers = [
    n => ({...n,props:{...n.props,disabled:true}}),
    n => ({...n,props:{...n.props,stateValues:{disabled:true}}}),
    n => ({...n,props:{...n.props,interactive:true}}),
    n => ({...n,props:{...n.props,pointerEvents:'auto'}}),
    n => ({...n,events:{...n.events,click:'injected'}}),
    n => ({...n,onClick:'injected'}),
    n => ({...n,children:n.children.slice().reverse()}),
    n => ({...n,children:[{...n.children[0]}, ...n.children.slice(1)]}),
    n => ({...n,children:[...n.children,ui.button({onClick:'injected'})]}),
    n => { n.children[0].key='other'; return n; },
    n => { n.children[0].events.click='injected'; return n; },
    n => { const owner=tabs?n.children[0].children[0]:n.children[0]; owner.props.disabled=false; return n; },
  ];
  const Outer = ui.component('navigation-outer', {}, () => Component(props));
  for (const modifier of modifiers) {
    navBad(()=>Component({...props,modifiers:[modifier]}));
    navBad(()=>ui.modify(Component(props),modifier));
    navBad(()=>Outer({key:'outer',modifiers:[modifier]}));
  }
  const root=Component(props);
  const styled=ui.modify(root,ui.styleModifier({width:120}),n=>({...n,props:{...n.props}}));
  navEq(styled.style.width,120); navEq(styled.key,root.key); navEq(styled.children,root.children);
}
for(const disabled of [false,true])for(const readOnly of [false,true]) {
  const root=Disclosure({...disclosureBase,disabled,readOnly});
  assertShell(root); navEq(root.key,closed.key); navEq(root.children.length,2);
  navEq(root.children[0].key,closed.children[0].key);
  navEq(root.children[0].props.disabled,disabled||readOnly);
  navEq(root.children[0].props.stateValues.selected,true);
  navEq(root.children[0].children[0].props.text,readOnly?'locked':'header');
  navEq(root.children[0].events.click,'toggle');
  navEq(root.children[0].events.secondaryClick,'secondary');
  navEq(root.children[0].events.auxiliaryClick,'auxiliary');
  assertContent(root.children[1]);
}
navBad(()=>Disclosure({...disclosureBase,readOnly:null}));
rejectModifiers(Disclosure,{...disclosureBase,readOnly:true},false);
const items=[1,1n,'1',9007199254740993n].map((id,i)=>Object.freeze({id,onClick:'tab'+i,disabled:i===0}));
for(const arrangement of ['top','leading']) {
  let panelCalls=0, observedReadOnly;
  const Tabs=navigation.defineTabs('tabs-test-'+arrangement, {arrangement,
    presentTab:p=>{observedReadOnly=p.readOnly;return {children:String(p.item.id)};},
    presentPanel:item=>{panelCalls++;return ui.button({key:String(item.id),onClick:'bodyAction',disabled:false});},
  });
  const p={key:'tabs',items,selected:1n};
  const missing=Tabs({...p,selected:2n}); navEq(panelCalls,0);navEq(missing.children.length,1);
  navEq(Tabs({...p,selected:null}).children.length,1); navEq(panelCalls,0);
  const open=Tabs(p);const strip=open.children[0],panel=open.children[1];
  navEq(panelCalls,1);navEq(open.key,missing.key);navEq(strip.key,missing.children[0].key);
  navEq(open.type,arrangement==='top'?'column':'row');
  navEq(strip.style.flexDirection,arrangement==='top'?'row':'column');
  for(const disabled of [false,true])for(const readOnly of [false,true]) {
    const root=Tabs({...p,disabled,readOnly});assertShell(root);navEq(observedReadOnly,readOnly);
    navEq(root.children[1].key,panel.key);assertContent(root.children[1]);
    const options=root.children[0].children;
    for(let i=0;i<items.length;i++) {
      navEq(options[i].props.disabled,disabled||readOnly||i===0);
      navEq(options[i].props.stateValues.selected,i===1);
      navEq(options[i].events.click,'tab'+i);
      navEq(options[i].key,strip.children[i].key);
    }
  }
  const switched=Tabs({...p,selected:'1'});navEq(switched.children[1].key===panel.key,false);
  const reordered=Tabs({...p,items:items.slice().reverse()});navEq(reordered.children[1].key,panel.key);
  navEq(reordered.children[0].children[2].key,strip.children[1].key);
  navBad(()=>Tabs({...p,readOnly:1}));
  rejectModifiers(Tabs,{...p,readOnly:true},true);
}
console.log(`Navigation modifier/readonly checks: ${navigationChecks}`);

// Composition guards must share the root policy and keep nested input owners
// valid, including in-place changes which retain the original child reference.
const { choice: SharedChoice } = await import(new URL('choice.js', api));
const { select: SharedSelect, comboBox: SharedCombo } = await import(new URL('select.js', api));
const { stepper: SharedStepper, numberField: SharedNumber } = await import(new URL('stepper.js', api));
const sharedItems = [{id:1,onClick:'choose-one'}, {id:1n,onClick:'choose-big'}];
let compositionChecks = 0;
function compositionBad(fn) { bad(fn); compositionChecks++; }
function compositionEq(a,b) { eq(a,b); compositionChecks++; }
function verifyComposition(Component, props, activation, nested = []) {
  const Outer = ui.component('composition-outer', {}, () => Component(props));
  const mutations = [
    n => ({...n,onClick:'injected'}),
    n => ({...n,props:{...n.props,disabled:true}}),
    n => ({...n,props:{...n.props,stateValues:{disabled:true}}}),
    n => ({...n,props:{...n.props,pointerEvents:'auto'}}),
    n => ({...n,events:{...n.events,click:'injected'}}),
    n => ({...n,children:n.children.slice().reverse()}),
    n => ({...n,children:[{...n.children[0]},...n.children.slice(1)]}),
    n => { n.children[0].key='changed'; return n; },
    n => { n.children[0].type='panel'; return n; },
    n => { activation(n).events.click='injected'; return n; },
    n => { activation(n).children.push(ui.button({onClick:'injected'})); return n; },
    ...nested,
  ];
  for (const modifier of mutations) {
    compositionBad(()=>Component({...props,modifiers:[modifier]}));
    compositionBad(()=>ui.modify(Component(props),modifier));
    compositionBad(()=>Outer({key:'outer',modifiers:[modifier]}));
  }
  const root=Component(props), action=activation(root).events.click;
  const styled=ui.modify(root,ui.styleModifier({width:123}), n=>({...n,props:{...n.props}}));
  compositionEq(styled.style.width,123);
  compositionEq(styled.key,root.key);
  compositionEq(styled.children,root.children);
  compositionEq(activation(styled).events.click,action);
}
const sharedOption = {present:p=>({children:String(p.item.id)})};
const SharedList = SharedChoice.define('shared-choice','single',sharedOption);
verifyComposition(SharedList,{key:'choice',items:sharedItems,selected:1n}, n=>n.children[0]);
for(const combo of [false,true]) {
  const Component=(combo?SharedCombo:SharedSelect).define('shared-select-'+combo,{
    presentTrigger:()=>({children:'trigger'}),presentOption:sharedOption.present,
    ...(combo?{presentQuery:()=>({children:'query'})}:{})});
  const props={key:'select',items:sharedItems,selected:1n,open:true,onToggle:'toggle',
    ...(combo?{selectedText:'big',query:'',onFocus:'focus'}:{})};
  verifyComposition(Component,props,n=>combo?n.children[0].children[1]:n.children[0],[
    n=>{n.children[1].children[0].events.click='injected';return n;},
    ...(combo?[
      n=>{n.children[0].children.reverse();return n;},
      n=>{n.children[0].children[0].key='changed';return n;},
      n=>{n.children[0].children[0].events.click='injected';return n;},
      n=>{n.children[0].props.disabled=true;return n;},
    ]:[]),
  ]);
}
for(const arrangement of ['inline','stacked'])for(const editable of [false,true]) {
  const Component=(editable?SharedNumber:SharedStepper).define('shared-stepper-'+arrangement+editable,{
    arrangement, presentValue:()=>editable?{children:'value'}:ui.row({children:ui.text('value')}),
    presentStep:p=>({children:p.direction})});
  const props={key:'stepper',value:1,onIncrement:'inc',onDecrement:'dec',canIncrement:true,canDecrement:true,
    ...(editable?{text:'1',onFocus:'focus'}:{})};
  const display = n=>arrangement==='inline'?n.children[1]:n.children[0];
  verifyComposition(Component,props,n=>arrangement==='inline'?n.children[0]:n.children[1].children[1],
    editable?[]:[
      n=>{display(n).children[0].events.click='injected';return n;},
      n=>{display(n).children[0].props.pointerEvents='auto';return n;},
      n=>{display(n).children[0].props.interactive=true;return n;},
      n=>{display(n).children[0].onClick='injected';return n;},
      n=>{display(n).children.push(ui.button({onClick:'injected'}));return n;},
    ]);
}
console.log(`Shared composition guard checks: ${compositionChecks}`);

// Both reduced-motion entry points must cover already-present custom values.
// Fail closed rather than let an undeclared custom signal animate by default.
const state = Object.freeze({selected:true, disabled:false});
const withState = ()=>ui.panel({stateValues:state});
const uncovered = interaction.source({reducedMotion:true,motions:{selected:120}});
bad(()=>ui.modify(withState(),uncovered));
const complete = interaction.source({reducedMotion:true,motions:{selected:120,disabled:50}});
const reduced = ui.modify(withState(),complete);
for (const name of ['hover','press','focus','focusVisible','selected','disabled']) {
  eq(reduced.props.stateMotions[name].durationMs,0);
}
eq(reduced.props.stateValues.selected,true);
eq(reduced.props.stateValues.disabled,false);
assert.strictEqual(ui.modify(reduced,complete),reduced);
const normal = ui.modify(withState(),interaction.source({motions:{selected:120}}));
eq(normal.props.stateMotions.selected.durationMs,120);
const declared = ui.modify(ui.panel(),interaction.source({values:{selected:true},reducedMotion:true}));
eq(declared.props.stateValues.selected,true);
eq(declared.props.stateMotions.selected.durationMs,0);

// Remaining composite families share the same owner checks. Virtual owners
// reject custom structural mutations even when an outer semantic wrapper adds them.
const { searchField: SharedSearch } = await import(new URL('text-field.js', api));
const { reorder: SharedReorder } = await import(new URL('reorder.js', api));
const { collection: SharedCollection } = await import(new URL('collection.js', api));
const beforeRemaining = compositionChecks;
const Search = SharedSearch.define('shared-search', {present: p=>({children:p.text}), presentClear:()=>({children:'clear'})});
const searchProps = {key:'search', value:'value', text:'draft', onFocus:'focus', onClear:'clear', canClear:true};
verifyComposition(Search, searchProps, n=>n.children[1], [
  n=>{n.children[0].events.click='injected';return n;},
  n=>{n.children[1].props.disabled=true;return n;},
]);
// Presentations receive a snapshot for display, not permission to change subsequent actions.
let focusSnapshot;
const MutatingSearch = SharedSearch.define('mutating-search', {
  present:p=>{
    focusSnapshot=p;
    compositionEq(Object.isFrozen(p),true);
    for(const [key,value] of [['onFocus','injected'],['onClear','injected'],['canClear',false],
      ['text','injected'],['value','injected'],['disabled',true],['modifiers',[]]]) {
      compositionBad(()=>{p[key]=value;});
    }
    return {children:p.text};
  },
  presentClear:p=>{
    compositionEq(p,focusSnapshot);
    compositionEq(p.text,'draft');
    compositionEq(p.canClear,true);
    return {children:'clear'};
  },
});
const search = MutatingSearch(searchProps);
compositionEq(Object.isFrozen(searchProps),false);
compositionEq(search.children[0].events.click,'focus');
compositionEq(search.children[0].children[0].props.text,'draft');
compositionEq(search.children[1].events.click,'clear');
compositionEq(search.children[1].props.disabled,false);
compositionBad(()=>MutatingSearch({...searchProps,modifiers:[n=>{
  n.children[1].events.click='injected';return n;
}]}));
const moveItems = [1,1n].map((id,i)=>({id,onMoveEarlier:'earlier:'+i,onMoveLater:'later:'+i,
  canMoveEarlier:true,canMoveLater:true}));
const reorderDefinition = {presentItem:item=>ui.text(String(item.id)), presentMove:p=>({children:p.direction})};
const Reorder = SharedReorder.define('shared-reorder',reorderDefinition);
verifyComposition(Reorder,{key:'order',items:moveItems},n=>n.children[0].children[1],[
  n=>{n.children[0].children[0].events.click='injected';return n;},
  n=>{n.children[0].children[2].key='injected';return n;},
  n=>{n.children[0].children.reverse();return n;},
]);
const MutatingReorder = SharedReorder.define('mutating-reorder',{
  presentItem:item=>{item.onMoveEarlier='injected';item.onMoveLater='injected';return ui.text(String(item.id));},
  presentMove:reorderDefinition.presentMove});
const move = MutatingReorder({key:'order',items:[{...moveItems[0]}]}).children[0];
compositionEq(move.children[1].events.click,'earlier:0');
compositionEq(move.children[2].events.click,'later:0');
for(const axis of ['x','y']) {
  const Window = SharedCollection.virtual('guarded-window-'+axis,axis,x=>x,x=>ui.text(String(x)));
  const props={key:'window',items:[1n,1],style:{width:100,height:40}};
  const Outer=ui.component('window-outer',{},()=>Window(props));
  const mutations=[
    n=>({...n,children:n.children.slice().reverse()}),
    n=>({...n,children:[{...n.children[0]},n.children[1]]}),
    n=>{n.children[0].key='other';return n;},
    n=>{n.children[0].type='panel';return n;},
    n=>{n.children[0].props.interactive=true;return n;},
    n=>{n.children[0].props.disabled=true;return n;},
    n=>{n.children[0].events.click='injected';return n;},
    n=>({...n,style:{...n.style,gap:3}}),
    n=>({...n,style:{...n.style,overflow:'visible'}}),
    n=>({...n,style:{...n.style,clip:false}}),
    n=>({...n,props:{...n.props,interactive:false}}),
    n=>({...n,props:{...n.props,disabled:true}}),
    n=>({...n,onClick:'injected'}),
  ];
  for(const modifier of mutations) {
    compositionBad(()=>ui.modify(Window(props),modifier));
    compositionBad(()=>Outer({key:'wrapper',modifiers:[modifier]}));
  }
  const root=Window(props);
  const styled=ui.modify(root,ui.styleModifier({width:80}),n=>({...n,props:{...n.props}}));
  compositionEq(styled.style.width,80);compositionEq(styled.children,root.children);
  compositionEq(styled.children[0].key,SharedCollection.virtualKey('guarded-window-'+axis,1n));
  const shifted=Window({...props,items:[1,2n]});
  compositionEq(shifted.children[0].key,root.children[1].key);
  compositionEq(Window({...props,items:[]}).key,root.key);
}
console.log(`Remaining composition guard checks: ${compositionChecks-beforeRemaining}`);

// Structural checks apply to direct compiled modifiers and coalesced style runs.
// They do not walk the projected rows on every ordinary style change.
const beforeCompiled = compositionChecks;
for (const axis of ['x','y']) {
  const Window = SharedCollection.virtual('compiled-window-'+axis, axis, x=>x, x=>ui.text(String(x)));
  const props = {key:'window', items:[1n,1], style:{width:100,height:40}};
  const Outer = ui.component('compiled-window-outer', {}, ()=>Window(props));
  const good = ui.styleModifier({width:80});
  for (const style of [{display:'block'}, {flexDirection:axis==='x'?'column':'row'},
    {overflow:'visible'}, {clip:false}, {gap:3}]) {
    const invalid = ui.styleModifier(style);
    compositionBad(()=>invalid(Window(props)));
    compositionBad(()=>ui.modify(Window(props),invalid));
    compositionBad(()=>ui.modify(Window(props),good,invalid));
    compositionBad(()=>ui.modify(Window(props),good,n=>({...n}),invalid));
    compositionBad(()=>Outer({key:'outer',modifiers:[good,invalid]}));
  }
  const original = Window(props);
  const styled = ui.modify(original,good,ui.styleModifier({height:60}));
  compositionEq(styled.style.width,80);
  compositionEq(styled.style.height,60);
  compositionEq(original.style.width,100);
  compositionEq(original.style.height,40);
  compositionEq(styled.children,original.children);
  compositionBad(()=>ui.styleModifier({gap:2})(styled));
  const direct = good(original);
  compositionEq(direct.style.width,80);
  compositionBad(()=>ui.styleModifier({clip:false})(direct));
  const outer = Outer({key:'outer',modifiers:[good,ui.styleModifier({height:60})]});
  compositionEq(outer.style.width,80);
  compositionEq(outer.style.height,60);
  compositionBad(()=>ui.modify(outer,ui.styleModifier({gap:2})));
  // Empty bootstrap is also guarded.
  compositionBad(()=>ui.modify(Window({...props,items:[]}),good,ui.styleModifier({clip:false})));
}
console.log(`Compiled virtual style guard checks: ${compositionChecks-beforeCompiled}`);
