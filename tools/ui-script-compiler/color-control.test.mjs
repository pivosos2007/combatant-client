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
const { color } = await import(new URL('paint.js', api));
const { colorControl } = await import(new URL('color-control.js', api));
let checks = 0;
const eq = (a, b) => { assert.deepEqual(a, b); checks++; };
const bad = f => { assert.throws(f, TypeError); checks++; };
let seed = 12345678;
for (let j = 0; j < 8192; j++) {
  seed = (Math.imul(seed, 1664525) + 1013904223) | 0;
  const p = colorControl.project(seed, 123);
  eq(color.toArgbInt(p.hex), seed);
  eq(color.toArgbInt(color.fromHsv(p.hue, p.saturation, p.brightness, p.alpha)), seed);
  eq(p.alphaByte, seed >>> 24);
  eq(p.opaque.slice(3), p.hex.slice(3));
  eq(p.transparent.slice(3), p.hex.slice(3));
  eq(p.opaque.slice(0, 3), '#FF');
  eq(p.transparent.slice(0, 3), '#00');
  eq(p.hueFraction >= 0 && p.hueFraction <= 1, true);
  eq(p.alphaFraction >= 0 && p.alphaFraction <= 1, true);
  eq(p.areaX >= 0 && p.areaX <= 1 && p.areaY >= 0 && p.areaY <= 1, true);
  eq(Object.isFrozen(p), true);
}
for (const gray of [0, 1, 127, 255]) for (const hint of [-720, -25, 0, 120, 360, 760, Number.MAX_VALUE]) {
  const p = colorControl.project(0x80000000 | gray << 16 | gray << 8 | gray, hint);
  eq(p.hue, color.wrapHue(hint));
  eq(p.saturation, 0);
}
const C = colorControl.define('Color', {present: (p, view, s) => ({children: [
  ui.text({text:view.hex}), ui.text({text:p.channel}), ...s.children]})});
const base = {key:'界😀', value:0x806699cc | 0, hueHint:20, supportsAlpha:true, channel:'alpha', onClick:'@mounted.activate:7'};
for (const channel of ['hue','alpha','area']) for (const supportsAlpha of [true,false])
for (const disabled of [true,false]) for (const readOnly of [true,false]) for (const reducedMotion of [true,false]) {
  const root = C({...base,channel,supportsAlpha,disabled,readOnly,reducedMotion});
  eq(root.type,'button'); eq(root.key,'@component:5:Color:3:界😀:'); eq(root.events.click,base.onClick);
  eq(root.props.disabled,disabled||readOnly||(channel==='alpha'&&!supportsAlpha));
  eq(root.props.stateValues.disabled,root.props.disabled);
  eq(root.children[0].props.text,'#806699CC'); eq(root.children[1].props.text,channel);
  for(const child of root.children) {
    eq(child.props.interactive,false); eq(child.props.pointerEvents,'none'); eq(Object.keys(child.events).length,0);
  }
  if(reducedMotion) for(const signal of ['hover','press','focus','focusVisible','disabled']) {
    eq(root.props.stateMotions[signal].durationMs,0);
  }
}
eq(ui.h(C,base,ui.text({text:'slot'})).children[2].props.text,'slot');
for(const patch of [{value:null},{value:1n},{value:0xffffffff},{value:-2147483649},{value:1.5},
  {hueHint:NaN},{hueHint:undefined},{channel:'bad'},{supportsAlpha:undefined},{disabled:1},{readOnly:null},
  {onClick:''},{onSecondaryClick:'extra'},{onAuxiliaryClick:'extra'}]) bad(()=>C({...base,...patch}));
bad(()=>C({...base,modifiers:[n=>({...n,events:{click:'bad'}})]}));
bad(()=>colorControl.define('bad',{present:()=>({}),unknown:1}));
const Bad = colorControl.define('bad',{present:()=>({children:ui.button({onClick:'nested'})})});
bad(()=>Bad(base));

const {settings, readCompositePresentation} = await import(new URL('settings.js', api));
const {renderTracked} = await import(new URL('dependency_tracking.js', api));
const correlation = 9007199254740993n;
const catalog = (value, extra = {}) => ({available:true, writable:true, editing:false,
  bindingId:correlation, revision:correlation+1n, acceptedThrough:correlation+2n, editId:0,
  committed:value, display:value, ...extra});
const semantic = {argb:base.value,rainbow:true,supportsAlpha:true};
const state = catalog(semantic);
eq(settings.readComposite('color',state)===state,true);
eq(settings.readComposite('color',null),null);
const redacted = new Proxy({available:false},{get(target,key) {
  if(key!=='available') throw Error('redacted payload read');
  return target[key];
}});
eq(settings.readComposite('color',redacted),null);
eq(settings.catalogColorChannel(redacted,'hue',0,'action'),null);
const ColorKit = colorControl.define('CatalogColor',{present:(props,p)=>({children:[
  ui.text(p.hex),ui.text(String(props.rainbow)),ui.text(String(props.editing))]})});
for(const channel of ['hue','alpha','area']) for(const writable of [true,false]) {
  const props = settings.catalogColorChannel(catalog(semantic,{writable}),channel,20,'@mounted.1.settingEdit');
  const root = ColorKit({key:channel,...props});
  eq(root.children[0].props.text,'#806699CC');
  eq(root.children[1].props.text,'true');
  eq(root.props.disabled,!writable);
}
const draft = catalog(semantic,{editing:true,editId:correlation,display:{...semantic,argb:-1}});
const draftProps = settings.catalogColorChannel(draft,'area',20,'@mounted.1.settingEdit');
eq(draftProps.value,-1); eq(draftProps.editing,true); eq(draftProps.disabled,false);
eq(settings.catalogColorChannel(catalog({...semantic,supportsAlpha:false}),'alpha',20,'action').disabled,true);
bad(()=>settings.catalogColorChannel(state,'bad',20,'action'));
bad(()=>settings.catalogColorChannel(state,'hue',Infinity,'action'));
bad(()=>settings.catalogColorChannel(state,'hue',20,' '));
for(const invalid of [{bindingId:0},{bindingId:2**53},{revision:-1},{acceptedThrough:-1n},
  {editing:true,editId:0},{editing:true,editId:correlation,writable:false},{editId:1},
  {editing:true,editId:correlation+3n},{available:undefined},{display:[]},{committed:{...semantic,argb:Infinity}}]) {
  bad(()=>settings.readComposite('color',catalog(semantic,invalid)));
}
bad(()=>settings.readComposite('unknown',null));
bad(()=>settings.readComposite('color',undefined));
// Read-side helpers must not materialize or subscribe to unvisited rows or receipt metadata.
const rows = new Proxy(['a','b'],{get(target,key) {
  if(key!=='length') throw Error('row read: '+String(key));
  return target.length;
}});
const listState = catalog(rows);
eq(settings.readComposite('string-list',listState)===listState,true);
eq(settings.readComposite('cooldown-rules',catalog(rows)).display===rows,true);
const colors = {entries:rows,fallback:{argb:-1,rainbow:false},supportsAlpha:true,
  listRevision:correlation,fallbackRevision:0};
eq(settings.readComposite('color-list',catalog(colors)).display===colors,true);
const gradient = {enabled:true,angleDegrees:90,stops:rows,maxStops:3,supportsAlpha:true,supportsRainbow:false};
eq(settings.readComposite('gradient',catalog(gradient)).display===gradient,true);
bad(()=>settings.readComposite('gradient',catalog({...gradient,maxStops:1})));
bad(()=>settings.readComposite('color-list',catalog({...colors,listRevision:2**53})));
bad(()=>settings.readComposite('string-list',catalog(Array(257))));
const tracked = renderTracked(ctx=>settings.readComposite('string-list',ctx.props.state).display.length,
  {props:{state:catalog(['a','b'],{receiptSequence:correlation,receiptResult:'COMMITTED'})}});
eq(tracked.tree,2);
eq(tracked.dependencies.some(d=>d[1].some(k=>k==='0'||k==='1'||k.startsWith('receipt'))),false);
// Presentation reads must not touch correlation metadata, even on an active draft.
const correlationFields = new Set(['bindingId','revision','acceptedThrough','editId',
  'receiptSequence','receiptResult','receiptEditId']);
const guardedPresentation = (value, displayOnly = false) => new Proxy(value,{get(target,key,receiver) {
  if (correlationFields.has(key) || (displayOnly && key === 'committed')) {
    throw Error('unnecessary presentation read: ' + String(key));
  }
  return Reflect.get(target,key,receiver);
}});
const presentationState = guardedPresentation(draft);
eq(readCompositePresentation('color',presentationState)===presentationState,true);
eq(settings.catalogColorChannel(guardedPresentation(draft,true),'area',20,'action'),
  settings.catalogColorChannel(draft,'area',20,'action'));
eq(readCompositePresentation('color',redacted),null);
for (const invalid of [{display:[]},{editing:true,writable:false},{writable:null},{editing:null}]) {
  bad(()=>settings.catalogColorChannel(guardedPresentation({...draft,...invalid},true),'hue',0,'action'));
}
bad(()=>readCompositePresentation('color',guardedPresentation({...draft,committed:[]})));
const colorDependencies = renderTracked(ctx=>settings.catalogColorChannel(ctx.props.state,'hue',0,'action'),
  {props:{state:draft}});
eq(colorDependencies.tree.value,-1);
eq(colorDependencies.dependencies.some(d=>d[1].some(k=>correlationFields.has(k)||k==='committed')),false);
const presentationDependencies = renderTracked(ctx=>readCompositePresentation('string-list',ctx.props.state).display.length,
  {props:{state:catalog(['a','b'])}});
eq(presentationDependencies.tree,2);
eq(presentationDependencies.dependencies.some(d=>d[1].some(k=>correlationFields.has(k)||k==='0'||k==='1')),false);
// Collection intents resolve against the full authoritative callback, not a visible window.
const {settingControl} = await import(new URL('setting-control.js', api));
const all = Object.freeze(['a','b','c','d']);
const propose = (op, source = all) => settings.collectionProposal('string-list',source,op);
eq(propose({type:'insert',item:'x',beforeId:'b'}),['a','x','b','c','d']);
eq(propose({type:'insert',item:'x',beforeId:null}),['a','b','c','d','x']);
eq(propose({type:'insert',item:'x',beforeId:null},[]),['x']);
eq(propose({type:'remove',id:'b'}),['a','c','d']);
eq(propose({type:'remove',id:'a'},['a']),[]);
eq(propose({type:'replace',id:'b',item:'x'}),['a','x','c','d']);
eq(propose({type:'move',id:'c',beforeId:'a'}),['c','a','b','d']);
eq(propose({type:'move',id:'a',beforeId:'d'}),['b','c','a','d']);
eq(propose({type:'move',id:'a',beforeId:null}),['b','c','d','a']);
eq(propose({type:'step',id:'c',direction:'earlier'}),['a','c','b','d']);
eq(propose({type:'step',id:'c',direction:'later'}),['a','b','d','c']);
eq(all,['a','b','c','d']);
for(const op of [{type:'insert',item:'a',beforeId:null},{type:'insert',item:'x',beforeId:'missing'},
  {type:'insert',item:'x'},{type:'remove',id:'missing'},{type:'remove',id:1},
  {type:'replace',id:'a',item:'b'},{type:'replace',id:'a',item:'a'},
  {type:'move',id:'b',beforeId:'b'},{type:'move',id:'b',beforeId:'c'},
  {type:'move',id:'d',beforeId:null},{type:'move',id:'b',beforeId:'missing'},
  {type:'step',id:'a',direction:'earlier'},{type:'step',id:'d',direction:'later'},
  {type:'step',id:'b',direction:'other'},{type:'unknown'},null]) eq(propose(op),null);
for(const source of [['a','a'],Array(1),[1],null,Array.from({length:257},(_,i)=>String(i))]) {
  eq(propose({type:'remove',id:'a'},source),null);
}
eq(propose({type:'insert',item:'new',beforeId:null},Array.from({length:256},(_,i)=>String(i))),null);
const first = Object.freeze({id:'a',override:null});
const second = Object.freeze({id:'b',override:Object.freeze({argb:-1,rainbow:true})});
const colorSnapshot = Object.freeze({...colors,entries:Object.freeze([first,second])});
const replacement = {id:'b',override:{argb:-2,rainbow:false}};
const colorProposal = settings.collectionProposal('color-list',colorSnapshot,{type:'replace',id:'b',item:replacement});
eq(colorProposal,[first,replacement]); eq(colorProposal[0]===first,true);
eq(colorSnapshot.entries,[first,second]);
eq(settings.collectionProposal('color-list',colorSnapshot,{type:'replace',id:'b',item:{id:'c',override:null}}),null);
const rule = Object.freeze({id:'minecraft:stone',enabled:true,seconds:10,uses:1,windowSeconds:0,
  scope:'always',trigger:'interact_accept',blockMode:'none'});
const another = Object.freeze({...rule,id:'minecraft:dirt'});
const ruleSource = Object.freeze([rule,another]);
eq(settings.collectionProposal('cooldown-rules',ruleSource,{type:'step',id:rule.id,direction:'later'}),[another,rule]);
eq(settings.collectionProposal('gradient',gradient,{type:'remove',id:'start'}),null);
const click = value => ({writable:true,editing:false,bindingId:correlation,sequence:correlation+1n,
  revision:correlation+2n,editId:0,committed:value,display:value,event:{type:'activate',action:'@mounted.settingEdit'}});
const callback = click(all);
const moved = settings.collectionProposal('string-list',callback.committed,{type:'step',id:'b',direction:'later'});
eq(settingControl.applyComposite(callback,'string-list',moved),
  ['apply',correlation,correlation+1n,correlation+2n,'string-list',['a','c','b','d']]);
const colorCommand = settingControl.applyComposite(click(colorSnapshot),'color-list',colorProposal);
eq(colorCommand[5],[['a',null],['b',[-2,false]]]);
replacement.override.argb=0;
eq(colorCommand[5],[['a',null],['b',[-2,false]]]);
// Proposal helpers do not confer write authority, and full semantic checks remain in the command path.
eq(settingControl.applyComposite({...callback,writable:false},'string-list',moved),null);
const invalid = propose({type:'insert',item:' ',beforeId:null});
eq(settingControl.applyComposite(callback,'string-list',invalid),null);
// Gradient editing keeps native endpoint coverage and stable equal-position ordering.
const start = Object.freeze({id:'start',position:0,argb:-1,rainbow:false});
const left = Object.freeze({id:'left',position:0.25,argb:-2,rainbow:false});
const right = Object.freeze({id:'right',position:0.25,argb:-3,rainbow:true});
const end = Object.freeze({id:'end',position:1,argb:-4,rainbow:false});
const gradSource = Object.freeze({enabled:true,angleDegrees:90,maxStops:5,supportsAlpha:true,
  supportsRainbow:true,stops:Object.freeze([start,left,right,end])});
const grad = (op, source=gradSource) => settings.gradientProposal(source,op);
const stopIds = proposal => proposal.stops.map(stop=>stop.id);
const extra = Object.freeze({id:'extra',position:0.25,argb:0x00112233,rainbow:false});
eq(stopIds(grad({type:'insert',stop:extra})),['start','left','right','extra','end']);
eq(stopIds(grad({type:'insert',stop:extra,beforeId:'right'})),['start','left','extra','right','end']);
eq(stopIds(grad({type:'move',id:'left',position:0.25,beforeId:null})),['start','right','left','end']);
eq(stopIds(grad({type:'move',id:'right',position:0.125})),['start','right','left','end']);
eq(stopIds(grad({type:'move',id:'left',position:0.75})),['start','right','left','end']);
const noMove = grad({type:'move',id:'left',position:0.25+Number.EPSILON});
eq(noMove.stops===gradSource.stops,true);
eq(grad({type:'move',id:'left',position:0.3}).stops[2].position,Math.fround(0.3));
eq(grad({type:'set-angle',angleDegrees:37.1}).angleDegrees,Math.fround(37.1));
eq(grad({type:'set-angle',angleDegrees:360}).angleDegrees,360);
eq(grad({type:'set-enabled',enabled:false}).enabled,false);
eq(grad({type:'set-enabled',enabled:false}).stops===gradSource.stops,true);
const recolored = grad({type:'recolor',id:'right',color:{argb:-123,rainbow:false}});
eq(recolored.stops[2],{id:'right',position:0.25,argb:-123,rainbow:false});
eq(recolored.stops[1]===left,true);
eq(stopIds(grad({type:'remove',id:'left'})),['start','right','end']);
eq(gradSource.stops,[start,left,right,end]);
eq(Object.keys(recolored).sort(),['angleDegrees','enabled','stops']);
const duplicateStart = {...gradSource,stops:[start,{...left,position:0},right,end]};
eq(stopIds(grad({type:'remove',id:'start'},duplicateStart)),['left','right','end']);
eq(stopIds(grad({type:'move',id:'start',position:0.5},duplicateStart)),['left','right','start','end']);
for(const op of [{type:'insert',stop:{...extra,id:'left'}},{type:'insert',stop:extra,beforeId:'end'},
  {type:'insert',stop:{...extra,id:'x'.repeat(65)}},{type:'insert',stop:{...extra,position:NaN}},
  {type:'remove',id:'start'},{type:'remove',id:'end'},{type:'remove',id:'absent'},
  {type:'move',id:'start',position:0.1},{type:'move',id:'end',position:0.99},
  {type:'move',id:'left',position:1.001},{type:'move',id:'left',position:0.25,beforeId:'left'},
  {type:'move',id:'left',position:0.5,beforeId:'right'},{type:'move',id:'right',position:0.25,beforeId:'absent'},
  {type:'recolor',id:'right',color:{argb:2**31,rainbow:false}},
  {type:'set-enabled',enabled:1},{type:'set-angle',angleDegrees:-1},{type:'set-angle',angleDegrees:Infinity},null]) {
  eq(grad(op),null);
}
eq(grad({type:'insert',stop:extra},{...gradSource,maxStops:4}),null);
eq(grad({type:'remove',id:'start'},{...gradSource,stops:[start,end]}),null);
for(const source of [{...gradSource,stops:[start,right,left,left,end]},
  {...gradSource,stops:[start,{...left,position:0.75},right,end]},
  {...gradSource,stops:[left,right,end]},{...gradSource,stops:[start,,end]}]) {
  eq(grad({type:'set-enabled',enabled:false},source),null);
}
const limited = {...gradSource,supportsAlpha:false,supportsRainbow:false,
  stops:[start,left,{...right,rainbow:false},end]};
eq(grad({type:'insert',stop:extra},limited),null);
eq(grad({type:'recolor',id:'left',color:{argb:-1,rainbow:true}},limited),null);
// An unchanged coordinate after an earlier preview must still be a complete valid proposal.
const gesture = {...click(gradSource),editing:true,editId:correlation,
  display:{...gradSource,stops:[start,right,{...left,position:0.75},end]},
  event:{type:'dragUpdate',button:0,action:'@mounted.settingEdit'}};
const returned = settings.gradientProposal(gesture.committed,{type:'move',id:'left',position:0.25});
eq(settingControl.previewComposite(gesture,'gradient',returned),
  ['preview',correlation,correlation+1n,correlation,'gradient',[true,90,
    [['start',0,-1,false],['left',0.25,-2,false],['right',0.25,-3,true],['end',1,-4,false]]]]);
eq(settingControl.applyComposite(click(gradSource),'gradient',recolored)[5],
  [true,90,[['start',0,-1,false],['left',0.25,-2,false],['right',0.25,-123,false],['end',1,-4,false]]]);
// Single mounted composite owner shares scalar bootstrap and guard semantics.
let presentations = 0;
const MountedColor = settingControl.defineColorChannel('alpha',1,{},(_props,_scope,controlled)=>{
  presentations++;
  return ColorKit({key:'channel',...controlled});
});
const mount = state => MountedColor({key:'color-slot',state,hueHint:20});
const empty = mount(null);
const hidden = mount(redacted);
eq(presentations,0);
eq(hidden.key,empty.key);
eq(empty.type,'button'); eq(empty.props.disabled,true);
eq(empty.props.interactive,false); eq(empty.props.pointerEvents,'none');
eq(empty.events.click,'@mounted.settingEdit'); eq(empty.children.length,0);
const mounted = mount(state);
eq(presentations,1);
eq(mounted.key.startsWith(empty.key),true);
eq(mounted.events.click,'@mounted.1.settingEdit');
eq(mounted.children[0].props.text,'#806699CC');
eq(mount(draft).props.disabled,false);
eq(mount(draft).children[0].props.text,'#FFFFFFFF');
eq(mount(guardedPresentation(draft,true)).children[0].props.text,'#FFFFFFFF');
eq(mount(catalog(semantic,{writable:false})).props.disabled,true);
eq(mount(catalog({...semantic,supportsAlpha:false})).props.disabled,true);
eq(mount(redacted).key,empty.key);
bad(()=>MountedColor({key:'color-slot',state,hueHint:NaN}));
bad(()=>settingControl.defineColorChannel('invalid',1,{},()=>null));
bad(()=>settingControl.defineColorChannel('area',1,{hueHint:30},()=>null));
bad(()=>settingControl.defineColorChannel('hue',1,{onClick:'fake'},()=>null));
bad(()=>settingControl.defineComposite('invalid',1,{},()=>null));
assert.throws(()=>settingControl.defineComposite('gradient',0,{},()=>null),RangeError);
bad(()=>settingControl.defineComposite('gradient',1,{value:gradSource},()=>null));
bad(()=>ui.modify(mounted,node=>({...node,events:{...node.events,click:'fake'}})));
bad(()=>ui.modify(mounted,node=>({...node,props:{...node.props,disabled:true}})));
bad(()=>ui.modify(empty,node=>({...node,children:[ui.text('leak')]})));
eq(ui.modify(mounted,ui.styleModifier({width:42})).style.width,42);
const {control} = await import(new URL('control.js',api));
const CompositeKit = control.defineButton('CompositeFixture','action',{
  present: props=>({children:ui.text(String(props.label))})});
for(const [kind,value,label] of [['color',semantic,'color'],['string-list',all,'string-list'],
  ['color-list',colorSnapshot,'color-list'],['cooldown-rules',ruleSource,'cooldown-rules'],
  ['gradient',gradSource,'gradient']]) {
  const Bound = settingControl.defineComposite(kind,1,{},(_props,_scope,controlled)=>{
    eq(controlled.committed,value); eq(controlled.value,value);
    eq(Object.isFrozen(controlled),true);
    return CompositeKit({key:'body',label,...controlled});
  });
  const node = Bound({key:'slot',state:guardedPresentation(catalog(value))});
  eq(node.events.click,'@mounted.1.settingEdit'); eq(node.props.disabled,false);
  eq(node.children[0].props.text,label);
  eq(Bound({key:'slot',state:catalog(value,{writable:false})}).props.disabled,true);
  eq(Bound({key:'slot',state:null}).children.length,0);
}
const BadComposite = settingControl.defineComposite('gradient',1,{},(_props,_scope,controlled)=>
  CompositeKit({key:'body',label:'bad',...controlled,onClick:'fake'}));
bad(()=>BadComposite({key:'slot',state:catalog(gradSource)}));
const BadDisabled = settingControl.defineComposite('gradient',1,{},(_props,_scope,controlled)=>
  CompositeKit({key:'body',label:'bad',...controlled,disabled:false}));
bad(()=>BadDisabled({key:'slot',state:catalog(gradSource,{writable:false})}));
// A passive CLICK shell owns one binding and multiple independently guarded kits.
const SelectMember = control.defineButton('CompositeSelection','checkbox',{
  present: props=>({children:ui.text(props.intent)})});
let memberPresentations = 0;
const Members = settingControl.defineCompositeActions('string-list',1,{},(_props,_scope,c)=>{
  memberPresentations++;
  eq(Object.isFrozen(c),true);
  return c.selected === undefined ? CompositeKit({label:c.intent,...c}) : SelectMember(c);
});
const members = Object.freeze([
  Object.freeze({key:'remove:a',intent:'remove:a',disabled:false}),
  Object.freeze({key:'move:b',intent:'move:b:earlier',disabled:true}),
  Object.freeze({key:'select:c',intent:'select:c',disabled:false,selected:true})
]);
const collectionShell = (state, entries=members) => Members({key:'list-slot',state,members:entries});
const blankShell = collectionShell(null);
eq(memberPresentations,0);
eq(blankShell.type,'column'); eq(blankShell.props.interactive,false);
eq(blankShell.props.pointerEvents,'none'); eq(blankShell.children.length,0);
eq(collectionShell(redacted).key,blankShell.key);
eq(memberPresentations,0);
const shell = collectionShell(catalog(all));
eq(shell.key,blankShell.key); eq(shell.children.length,3);
eq(shell.children.map(n=>n.events.click),members.map(m=>'@mounted.1.settingEdit:'+m.intent));
eq(shell.children.map(n=>n.props.disabled),[false,true,false]);
eq(shell.children[2].props.stateValues.selected,true);
eq(collectionShell(catalog(all),[]).key,shell.key);
eq(collectionShell(catalog(all),members.slice().reverse()).children.map(n=>n.key),shell.children.map(n=>n.key).reverse());
eq(collectionShell(catalog(all,{writable:false})).children.every(n=>n.props.disabled),true);
eq(collectionShell(catalog(all,{editing:true,editId:correlation})).children.every(n=>n.props.disabled),true);
for (const entries of [[members[0],members[0]], [members[0],{...members[1],intent:members[0].intent}],
  [{...members[0],disabled:0}], [{...members[0],selected:0}], [{...members[0],key:''}],
  [{...members[0],intent:'trailing '}], [{...members[0],intent:'x'.repeat(513)}], Array(1), null]) {
  bad(()=>collectionShell(catalog(all),entries));
}
// Raw semantic button kits have the same invariants, even without a control.defineButton guard.
const RawMember = ui.component('RawCompositeMember',{},(props,scope)=>ui.button({
  key:scope.key,interactive:true,disabled:props.disabled,onClick:props.onClick,
  stateValues:{disabled:props.disabled},children:ui.text({text:'member',interactive:false,pointerEvents:'none'})
}));
const rawMembers = settingControl.defineCompositeActions('string-list',1,{},(_p,_s,c)=>RawMember(c));
const makeRaw = ()=>rawMembers({key:'raw-list',state:catalog(all),members:members.slice(0,1)});
const rawShell = makeRaw();
eq(ui.modify(rawShell,ui.styleModifier({width:42})).style.width,42);
for (const change of [
  n=>({...n,children:[]}),
  n=>({...n,children:n.children.map(c=>({...c}))}),
  n=>({...n,props:{...n.props,disabled:true}}),
  n=>{n.children[0].events.click='other';return n;},
  n=>{n.children[0].children.push(ui.button({onClick:'injected'}));return n;},
]) bad(()=>ui.modify(makeRaw(),change));
const WrongMemberKey = settingControl.defineCompositeActions('string-list',1,{},(_p,_s,c)=>RawMember({...c,key:'other'}));
bad(()=>WrongMemberKey({key:'raw-list',state:catalog(all),members:members.slice(0,1)}));
// A later presenter must not redefine a previously admitted member's identity.
let admittedMember;
const MutatingMembers = settingControl.defineCompositeActions('string-list',1,{},(_p,_s,c)=>{
  const node=RawMember(c);
  if (c.key===members[0].key) admittedMember=node;
  else admittedMember.key=RawMember({...c,key:'replacement'}).key;
  return node;
});
bad(()=>MutatingMembers({key:'mutating-members',state:catalog(all),members:members.slice(0,2)}));

bad(()=>settingControl.defineCompositeActions('unknown',1,{},()=>null));
bad(()=>settingControl.defineCompositeActions('string-list',1,{members},()=>null));
assert.throws(()=>settingControl.defineCompositeActions('string-list',0,{},()=>null),RangeError);
// Recover only the fresh admitted intent and resolve it against committed data, not rendered indices.
const eventRef = shell.children[0].events.click;
const activate = {...click(['d','a','c']),event:{type:'activate',action:eventRef}};
eq(settingControl.primaryIntent(activate),'remove:a');
const removal = settings.collectionProposal('string-list',activate.committed,{type:'remove',id:'a'});
eq(settingControl.applyComposite(activate,'string-list',removal)[5],['d','c']);
eq(settingControl.primaryIntent({...activate,event:{type:'pointerClick',button:0,action:eventRef}}),'remove:a');
for(const event of [{type:'pointerClick',button:1,action:eventRef},{type:'dragBegin',button:0,action:eventRef},
  {type:'keyDown',action:eventRef},{type:'textInput',action:eventRef},{type:'activate',action:'@mounted.settingEdit'},
  {type:'activate',action:'@mounted.0.settingEdit:remove:a'},{type:'activate',action:'@mounted.256.settingEdit:remove:a'},
  {type:'activate',action:'@mounted.settingEdit:bad '},{type:'activate',action:'other'}]) {
  eq(settingControl.primaryIntent({...activate,event}),null);
}
eq(settingControl.primaryIntent({...activate,writable:false}),null);
eq(settingControl.primaryIntent({...activate,editing:true,editId:correlation}),null);
eq(settingControl.primaryIntent({...activate,sequence:2**53}),null);
// Collection row projections use full-source policy even when only one row is visible.
const rowPolicy = {canRemove:true,canMoveEarlier:true,canMoveLater:false};
const rowActions = settings.collectionRowActions('string-list','b',rowPolicy);
eq(rowActions.map(m=>m.disabled),[false,false,true]);
eq(new Set(rowActions.map(m=>m.key)).size,3);
eq(rowActions.map(m=>settings.collectionIntentOperation('string-list',m.intent)),[
  {type:'remove',id:'b'},{type:'step',id:'b',direction:'earlier'},{type:'step',id:'b',direction:'later'}]);
const rowShell = collectionShell(catalog(all),rowActions);
eq(rowShell.children.map(n=>n.props.disabled),[false,false,true]);
const rowClick = (source, node) => ({...click(source),event:{type:'activate',action:node.events.click}});
// A refreshed callback can have different full-source ordering than the render window.
const fresh = Object.freeze(['d','c','b','a']);
eq(settingControl.applyCollectionIntent(rowClick(fresh,rowShell.children[1]),'string-list'),
  ['apply',correlation,correlation+1n,correlation+2n,'string-list',['d','b','c','a']]);
eq(settingControl.applyCollectionIntent(rowClick(fresh,rowShell.children[0]),'string-list')[5],['d','c','a']);
eq(settingControl.applyCollectionIntent(rowClick(['b','a'],rowShell.children[1]),'string-list'),null);
eq(settingControl.applyCollectionIntent(rowClick(['a','c'],rowShell.children[0]),'string-list'),null);
eq(settingControl.applyCollectionIntent(rowClick(['b','b'],rowShell.children[0]),'string-list'),null);
eq(settingControl.applyCollectionIntent(rowClick(colorSnapshot,rowShell.children[0]),'color-list'),null);
eq(settingControl.applyCollectionIntent({...rowClick(fresh,rowShell.children[0]),writable:false},'string-list'),null);
eq(settingControl.applyCollectionIntent({...rowClick(fresh,rowShell.children[0]),editing:true,editId:correlation},'string-list'),null);
// The action grammar is unambiguous for punctuation, Unicode and trailing spaces.
for(const key of ['a:b!','😀','space ','x'.repeat(256),'\u00a0']) {
  const [member] = settings.collectionRowActions('string-list',key,rowPolicy);
  const ref = settingControl.action(1,member.intent);
  eq(settings.collectionIntentOperation('string-list',member.intent),{type:'remove',id:key});
  const input = {...click([key,'other']),event:{type:'pointerClick',button:0,action:ref}};
  eq(settingControl.applyCollectionIntent(input,'string-list')[5],['other']);
}
for(const key of ['', 'a\u0000b', 'a\u0085b', 'x'.repeat(257)]) {
  eq(settings.collectionRowActions('string-list',key,rowPolicy),[]);
}
for(const invalidIntent of ['remove:b','collection:string-list:remove:b','collection:string-list:insert:b!',
  'collection:string-list:earlier:!', 'collection:color-list:remove:b!', 'collection:string-list:remove:b\u0000!']) {
  eq(settings.collectionIntentOperation('string-list',invalidIntent),null);
}
bad(()=>settings.collectionRowActions('string-list','b',{canRemove:true,canMoveEarlier:true}));
const [removeColor] = settings.collectionRowActions('color-list',second,rowPolicy);
const colorInput = {...click(colorSnapshot),event:{type:'activate',action:settingControl.action(1,removeColor.intent)}};
eq(settingControl.applyCollectionIntent(colorInput,'color-list')[5],[['a',null]]);
const [,earlierRule] = settings.collectionRowActions('cooldown-rules',another,rowPolicy);
const ruleInput = {...click(ruleSource),event:{type:'activate',action:settingControl.action(1,earlierRule.intent)}};
eq(settingControl.applyCollectionIntent(ruleInput,'cooldown-rules')[5].map(r=>r[0]),[another.id,rule.id]);
// A single row projection never reads an adjacent row or any non-identity fields.
const rowOnly = new Proxy(second,{get(target,key){if(key!=='id') throw Error('unexpected row read');return target.id;}});
eq(settings.collectionRowActions('color-list',rowOnly,rowPolicy),settings.collectionRowActions('color-list',second,rowPolicy));
// Keyed passive rows retain the catalog owner and do not add a semantic hop.
let rowPresentations = 0, rowMemberPresentations = 0;
const Rows = settingControl.defineCompositeRows('string-list',1,{},(_p,_s,row)=>{
  rowPresentations++;
  return ui.text({text:row.data});
},(_p,_s,row,c)=>{
  rowMemberPresentations++;
  eq(row.members.some(m=>m.intent===c.intent),true);
  return c.selected === undefined ? CompositeKit({label:row.data,...c}) : SelectMember(c);
});
const authoredRows = ['a','b'].map(id=>({key:id,data:'Label '+id,members:[
  {...settings.collectionRowActions('string-list',id,rowPolicy)[0],key:'remove'},
  {...settings.collectionRowActions('string-list',id,rowPolicy)[1],key:'earlier'}]}));
const makeRows = (state=catalog(['a','b']),rows=authoredRows)=>Rows({key:'rows-slot',state,rows});
const bootRows = makeRows(null);
eq(bootRows.children.length,0); eq(makeRows(redacted).key,bootRows.key);
eq(rowPresentations,0); eq(rowMemberPresentations,0);
const eagerRows = makeRows();
eq(eagerRows.key,bootRows.key); eq(eagerRows.children.map(n=>n.key),['row:a','row:b']);
eq(rowPresentations,2); eq(rowMemberPresentations,4);
for (let i=0;i<authoredRows.length;i++) {
  const row = eagerRows.children[i];
  eq(row.type,'row'); eq(row.props.interactive,false); eq(row.props.pointerEvents,'none');
  eq(row.children[0].children[0].props.text,authoredRows[i].data);
  eq(row.children[0].children[0].props.interactive,false);
  eq(row.children.slice(1).map(n=>n.events.click),authoredRows[i].members.map(m=>settingControl.action(1,m.intent)));
}
eq(eagerRows.children[0].children[1].key,eagerRows.children[1].children[1].key);
const reversedRows = makeRows(catalog(['b','a']),authoredRows.slice().reverse());
eq(reversedRows.children.map(n=>n.key),['row:b','row:a']);
eq(reversedRows.children[0].children.map(n=>n.key),eagerRows.children[1].children.map(n=>n.key));
for(const state of [catalog(['a','b'],{writable:false}),catalog(['a','b'],{editing:true,editId:correlation})]) {
  eq(makeRows(state).children.every(row=>row.children.slice(1).every(n=>n.props.disabled)),true);
}
const rowInput = {...click(['b','a']),event:{type:'activate',action:eagerRows.children[0].children[1].events.click}};
eq(settingControl.applyCollectionIntent(rowInput,'string-list')[5],['b']);
for(const rows of [[authoredRows[0],authoredRows[0]],
  [authoredRows[0],{...authoredRows[1],members:authoredRows[0].members}],
  [{...authoredRows[0],members:[authoredRows[0].members[0],authoredRows[0].members[0]]}],
  [{...authoredRows[0],key:''}],Array(1),null]) bad(()=>makeRows(catalog(['a','b']),rows));
eq(ui.modify(makeRows(),ui.styleModifier({width:42})).style.width,42);
for(const modifier of [
  n=>({...n,children:n.children.slice().reverse()}),
  n=>{n.children[0].key='other';return n;},
  n=>{n.children[0].props.disabled=true;return n;},
  n=>{n.children[0].children[0].children[0].events.click='injected';return n;},
  n=>{n.children[0].children[1].events.click='injected';return n;},
  n=>{n.children[0].children[1]={...n.children[0].children[1]};return n;},
  n=>{n.children[0].children.push(ui.button({onClick:'injected'}));return n;}
]) bad(()=>ui.modify(makeRows(),modifier));
const InteractiveLabelRows = settingControl.defineCompositeRows('string-list',1,{},
  ()=>ui.button({onClick:'injected'}),(_p,_s,_row,c)=>CompositeKit({label:'Action',...c}));
bad(()=>InteractiveLabelRows({key:'bad-label',state:catalog(['a','b']),rows:authoredRows}));
bad(()=>settingControl.defineCompositeRows('string-list',1,{rows:authoredRows},()=>null,()=>null));
const NoLabelRows = settingControl.defineCompositeRows('string-list',1,{},()=>null,
  (_p,_s,_row,c)=>CompositeKit({label:'Action',...c}));
eq(NoLabelRows({key:'no-label',state:catalog(['a','b']),rows:authoredRows}).children[0].children.length,2);
let admittedRowMember;
const MutatingRowBody = settingControl.defineCompositeRows('string-list',1,{},(_p,_s,row)=>{
  admittedRowMember.key=RawMember({key:'replacement',onClick:'other',disabled:false}).key;
  return ui.text(row.data);
},(_p,_s,_row,c)=>{
  const node=RawMember(c);
  if(c.key==='remove') admittedRowMember=node;
  return node;
});
bad(()=>MutatingRowBody({key:'mutating-row',state:catalog(['a','b']),rows:authoredRows}));

// A virtual owner is a keyed SCROLL child of the passive catalog identity.
const {collection} = await import(new URL('collection.js',api));
const access = {available:true,writable:true,editing:false};
let windowRows = 0, windowMembers = 0, windowProjections = 0;
// Native source sends only the visible row data and full-source policy, not JS actions.
const virtualRows = ['a','b'].map(id=>({key:id,data:{id,label:'Label '+id,policy:rowPolicy}}));
const projectWindowMembers = row => settings.collectionRowActions('string-list',row.data.id,row.data.policy).slice(0,2);
const WindowRows = settingControl.defineCompositeVirtualRows('string-list','list-index',2,{},
  row=>{windowProjections++;return projectWindowMembers(row);},
  (_p,_s,row)=>{windowRows++;return ui.text({text:row.data.label});},
  (_p,_s,row,c)=>{
    windowMembers++;
    eq(Object.hasOwn(c,'committed'),false); eq(Object.hasOwn(c,'value'),false);
    return CompositeKit({label:row.data.label,...c});
  });
const windowOf = (rows, projectedAccess=access, extra={})=>WindowRows({key:'list-slot',rows,
  access:projectedAccess,viewportStyle:{width:150,height:90},...extra});
const emptyWindow = windowOf([],null);
const scrollOf = node=>node.children[0];
const itemOf = (node,index=0)=>scrollOf(node).children[index].children[0];
eq(scrollOf(emptyWindow).type,'scroll'); eq(scrollOf(emptyWindow).children.length,0);
eq(windowRows,0); eq(windowMembers,0); eq(windowProjections,0);
eq(windowOf([],redacted).key,emptyWindow.key);
eq(scrollOf(windowOf([],redacted)).key,scrollOf(emptyWindow).key);
bad(()=>windowOf(virtualRows,redacted)); eq(windowRows,0);
const onlyB = windowOf([virtualRows[1]]);
eq(onlyB.key,emptyWindow.key); eq(scrollOf(onlyB).key,scrollOf(emptyWindow).key);
eq(scrollOf(onlyB).children[0].key,collection.virtualKey('list-index','b'));
eq(windowRows,1); eq(windowMembers,2); eq(windowProjections,1);
const bRow = itemOf(onlyB);
eq(bRow.children[1].events.click,settingControl.action(2,projectWindowMembers(virtualRows[1])[0].intent));
const both = windowOf(virtualRows);
eq(scrollOf(both).children[1].key,scrollOf(onlyB).children[0].key);
eq(itemOf(both,1).children[1].key,bRow.children[1].key);
eq(scrollOf(windowOf(virtualRows.slice().reverse())).children.map(n=>n.key),
  ['b','a'].map(key=>collection.virtualKey('list-index',key)));
// The only displayed row can move earlier in the full model; never infer a window boundary.
const offscreen = {...click(['a','b','c']),event:{type:'activate',action:bRow.children[2].events.click}};
eq(settingControl.applyCollectionIntent(offscreen,'string-list')[5],['b','a','c']);
const vanished = {...offscreen,committed:['a','c'],display:['a','c']};
eq(settingControl.applyCollectionIntent(vanished,'string-list'),null);
for(const flags of [{...access,writable:false},{...access,editing:true}]) {
  eq(itemOf(windowOf([virtualRows[1]],flags)).children.slice(1).every(n=>n.props.disabled),true);
}
bad(()=>windowOf([],{...access,writable:false,editing:true}));
bad(()=>windowOf([],{...access,available:undefined}));
bad(()=>windowOf([virtualRows[0],virtualRows[0]]));
bad(()=>windowOf([virtualRows[0],{...virtualRows[1],data:virtualRows[0].data}]));
bad(()=>windowOf(Array(1)));
bad(()=>windowOf(authoredRows)); // reject a transported member array
bad(()=>windowOf([{key:'a'}])); // missing row payload
bad(()=>windowOf([{...virtualRows[0],data:{...virtualRows[0].data,policy:null}}]));
const InvalidProjector = settingControl.defineCompositeVirtualRows('string-list','invalid-index',2,{},
  ()=>null,()=>null,()=>null);
bad(()=>InvalidProjector({key:'invalid',access,rows:virtualRows}));
bad(()=>windowOf([],access,{state:catalog(all)}));
eq(scrollOf(windowOf([],access,{viewportStyle:{overflow:'hidden'}})).style.overflow,'scroll-y');
bad(()=>windowOf([],catalog(all)));
for (const hops of [0,1,1.5,256,NaN,Infinity]) {
  assert.throws(()=>settingControl.defineCompositeVirtualRows('string-list','list-index',hops,{},
    ()=>[],()=>null,()=>null),RangeError); checks++;
}
bad(()=>settingControl.defineCompositeVirtualRows('gradient','list-index',2,{},()=>[],()=>null,()=>null));
eq(ui.modify(windowOf(virtualRows),ui.styleModifier({width:200})).style.width,200);
for(const modifier of [
  n=>({...n,children:[]}),
  n=>{scrollOf(n).key='other';return n;},
  n=>{scrollOf(n).style.overflow='hidden';return n;},
  n=>{scrollOf(n).children.reverse();return n;},
  n=>{scrollOf(n).children[0].children[0]={...itemOf(n)};return n;},
  n=>{itemOf(n).children[1].events.click='injected';return n;},
  n=>{itemOf(n).children[0].children[0].events.click='injected';return n;}
]) bad(()=>ui.modify(windowOf(virtualRows),modifier));
// Captured drag is routed through existing native commands, never a JS session store.
const dragAction = '@mounted.1.settingEdit';
const dragEvent = (type,extra={})=>({type,action:dragAction,button:0,localX:10,localY:5,width:20,height:10,...extra});
const dragBase = {...click(10),sequence:correlation+1n,event:dragEvent('dragBegin')};
let proposalCalls = 0;
const scalarDrag = props=>settingControl.dragScalar(props,'i32',p=>{
  proposalCalls++; eq(p.event.type,'dragUpdate'); return p.event.localX;
});
eq(scalarDrag(dragBase),['begin',correlation,correlation+1n,correlation+2n]);
eq(proposalCalls,0);
const updating = {...dragBase,editing:true,editId:correlation+1n,sequence:correlation+2n,event:dragEvent('dragUpdate')};
eq(scalarDrag(updating),['preview',correlation,correlation+2n,correlation+1n,'i32',10]);
eq(proposalCalls,1);
eq(settingControl.dragScalar(updating,'i32',()=>NaN),['preview',correlation,correlation+2n,correlation+1n,'i32',null]);
for(const p of [{...updating,writable:false},{...updating,editing:false},{...updating,committed:'bad'},
  {...updating,event:dragEvent('dragUpdate',{button:1})}, {...updating,event:dragEvent('dragUpdate',{action:dragAction+':intent'})},
  {...updating,event:{type:'activate',action:dragAction}},{...updating,event:{type:'textInput',action:dragAction,text:'1'}}]) {
  eq(scalarDrag(p),null);
}
eq(proposalCalls,1);
const previewReceipt = {status:'DELIVERED',result:'PREVIEWED',bindingId:correlation,
  sequence:correlation+2n,acceptedThrough:correlation+2n,editId:0};
const release = {...updating,sequence:correlation+3n,event:dragEvent('dragEnd'),previousReceipt:previewReceipt};
eq(scalarDrag(release),['commit',correlation,correlation+3n,correlation+1n]);
for(const receipt of [undefined,null,{status:'NO_COMMAND'},{...previewReceipt,status:'FAILED'},
  {...previewReceipt,result:'INVALID'},{...previewReceipt,result:'BEGUN'},{...previewReceipt,bindingId:correlation+1n},
  {...previewReceipt,sequence:correlation+1n},{...previewReceipt,acceptedThrough:correlation+1n},
  {...previewReceipt,sequence:2**53},{...previewReceipt,editId:correlation+1n}]) {
  eq(scalarDrag({...release,previousReceipt:receipt}),['cancel',correlation,correlation+3n,correlation+1n]);
}
eq(scalarDrag({...release,editId:correlation+2n}),['cancel',correlation,correlation+3n,correlation+2n]);
eq(scalarDrag({...release,committed:'bad'}),['cancel',correlation,correlation+3n,correlation+1n]);
eq(scalarDrag({...release,editing:false}),null);
eq(proposalCalls,1);
const boundary = Number.MAX_SAFE_INTEGER;
const boundaryReceipt = {...previewReceipt,bindingId:1,sequence:boundary,acceptedThrough:BigInt(boundary)};
eq(scalarDrag({...release,bindingId:1n,sequence:BigInt(boundary)+1n,editId:boundary-1,previousReceipt:boundaryReceipt}),
  ['commit',1n,BigInt(boundary)+1n,boundary-1]);
// Composite lowering shares the same phase router. Restore original value after a moved draft.
const dragGradient = {...updating,committed:gradSource,display:gesture.display};
const gradientDrag = p=>settingControl.dragComposite(p,'gradient',v=>settings.gradientProposal(v.committed,
  {type:'move',id:'left',position:v.event.localX/v.event.width}));
eq(gradientDrag({...dragGradient,event:dragEvent('dragUpdate',{localX:5})})[5],
  [true,90,[['start',0,-1,false],['left',0.25,-2,false],['right',0.25,-3,true],['end',1,-4,false]]]);
eq(gradientDrag({...dragGradient,event:dragEvent('dragUpdate',{width:0})})[5],null);
eq(gradientDrag({...dragGradient,event:dragEvent('dragEnd'),sequence:release.sequence,previousReceipt:previewReceipt}),
  ['commit',correlation,correlation+3n,correlation+1n]);
eq(gradientDrag({...dragGradient,event:dragEvent('dragEnd'),sequence:release.sequence,previousReceipt:{status:'NO_COMMAND'}}),
  ['cancel',correlation,correlation+3n,correlation+1n]);
bad(()=>settingControl.dragScalar(updating,'i32',null));
// Focused editing chooses one semantic operation without inventing caret/IME or key mapping.
const focusedKey = (extra={})=>({type:'keyDown',action:dragAction,physicalKey:1,shortcutKey:1,
  modifiers:0,repeat:false,width:20,height:10,...extra});
const focusedText = text=>({type:'textInput',action:dragAction,text});
const textIdle = {...click('old'),event:focusedKey()};
const textActive = {...textIdle,editing:true,editId:correlation+1n,sequence:correlation+2n,display:'draft'};
const focused = (p,decision)=>settingControl.focusedScalar(p,'text',()=>decision);
eq(focused(textIdle,{type:'begin'}),['begin',correlation,correlation+1n,correlation+2n]);
eq(focused({...textIdle,event:focusedText('界😀')},{type:'apply',value:'界😀'}),
  ['apply',correlation,correlation+1n,correlation+2n,'text','界😀']);
eq(settingControl.focusedScalar({...textActive,event:focusedText('界😀')},'text',p=>{
  eq(p.event.type,'textInput'); return {type:'preview',value:p.display+p.event.text};
}),['preview',correlation,correlation+2n,correlation+1n,'text','draft界😀']);
eq(focused(textActive,{type:'preview',value:null}),['preview',correlation,correlation+2n,correlation+1n,'text',null]);
eq(focused(textActive,{type:'preview',value:42}),['preview',correlation,correlation+2n,correlation+1n,'text',null]);
eq(focused(textIdle,{type:'apply',value:null}),null);
eq(focused(textIdle,{type:'preview',value:'x'}),null);
eq(focused(textActive,{type:'apply',value:'x'}),null);
eq(focused(textActive,{type:'begin'}),null);
eq(focused(textIdle,{type:'commit'}),null);
eq(focused(textActive,null),null);
eq(focused(textActive,{type:'unknown'}),null);
// An intervening navigation event can produce NO_COMMAND, so don't reuse the drag receipt fence.
const afterNavigation = {...textActive,sequence:correlation+3n,previousReceipt:{status:'NO_COMMAND'}};
eq(focused(afterNavigation,{type:'commit'}),['commit',correlation,correlation+3n,correlation+1n]);
eq(focused(afterNavigation,{type:'cancel'}),['cancel',correlation,correlation+3n,correlation+1n]);
for(const type of ['begin','commit','cancel']) {
  const p = type==='begin'?textIdle:textActive;
  eq(focused({...p,event:focusedKey({repeat:true})},{type}),null);
  eq(focused({...p,event:focusedText('x')},{type}),null);
}
eq(focused({...textIdle,event:focusedKey({repeat:true})},{type:'apply',value:'x'})[5],'x');
eq(focused({...textActive,event:focusedKey({repeat:true})},{type:'preview',value:'x'})[5],'x');
let decisionCalls=0;
for(const p of [{...textIdle,event:{type:'activate',action:dragAction}},
  {...textIdle,event:dragEvent('dragBegin')},{...textIdle,event:{type:'pointerClick',action:dragAction,button:0}},
  {...textIdle,event:focusedKey({action:dragAction+':intent'})},{...textIdle,event:focusedKey({repeat:undefined})},
  {...textIdle,event:focusedText(null)},{...textIdle,writable:false},{...textIdle,revision:-1},
  {...textIdle,committed:0},{...textActive,sequence:textActive.editId}, {...textActive,sequence:2**53}]) {
  eq(settingControl.focusedScalar(p,'text',()=>{decisionCalls++;return {type:'apply',value:'x'};}),null);
}
eq(decisionCalls,0);
const exactFocused = {...textActive,editId:boundary,sequence:BigInt(boundary)+1n};
eq(focused(exactFocused,{type:'cancel'}),['cancel',correlation,BigInt(boundary)+1n,boundary]);
const colorFocused = {...click(semantic),event:focusedKey()};
eq(settingControl.focusedComposite(colorFocused,'color',p=>({type:'apply',value:{argb:p.committed.argb,rainbow:false}})),
  ['apply',correlation,correlation+1n,correlation+2n,'color',[semantic.argb,false]]);
const focusedList = {...textActive,committed:all,display:all};
eq(settingControl.focusedComposite(focusedList,'string-list',p=>({type:'preview',value:
  settings.collectionProposal('string-list',p.committed,{type:'remove',id:'b'})}))[5],['a','c','d']);
eq(settingControl.focusedComposite(focusedList,'string-list',()=>({type:'preview',value:['a','a']}))[5],null);
bad(()=>settingControl.focusedScalar(textIdle,'text',null));
// Shared geometry works with captured coordinates outside the control. Only the chosen axis is sampled.
const {range} = await import(new URL('range.js', api));
const pointerGeometry = {localX:5,localY:8,width:20,height:10};
eq(range.pointerFraction(pointerGeometry),0.25);
eq(range.pointerFraction(pointerGeometry,'y'),0.8);
eq(range.pointerFraction(pointerGeometry,'x',true),0.75);
eq(range.pointerFraction({...pointerGeometry,localX:-100}),0);
eq(range.pointerFraction({...pointerGeometry,localX:Number.MAX_VALUE,width:Number.MIN_VALUE}),1);
eq(range.pointerFraction({...pointerGeometry,localX:0,width:Number.MIN_VALUE}),0);
eq(range.pointerFraction({localX:1,width:2,get localY(){throw Error('unused axis');}}),0.5);
for (const geometry of [null,{}, {...pointerGeometry,width:0},{...pointerGeometry,width:-1},
  {...pointerGeometry,width:Infinity},{...pointerGeometry,localX:NaN},{...pointerGeometry,localX:'5'}]) {
  eq(range.pointerFraction(geometry),null);
  eq(range.pointerValue('f64',geometry,0,1),null);
}
eq(range.pointerFraction(pointerGeometry,'z'),null);
eq(range.pointerFraction(pointerGeometry,'x',1),null);
eq(range.pointerValue('i32',pointerGeometry,-2,4),0);
eq(range.pointerValue('i32',{...pointerGeometry,localX:10},-2147483648,2147483647),0);
eq(range.pointerValue('f32',pointerGeometry,0,0.3),Math.fround(0.075));
eq(range.pointerValue('f64',pointerGeometry,0,100,'x',true),75);
const extremeGeometry = {...pointerGeometry,localX:10};
eq(range.pointerValue('f64',extremeGeometry,-Number.MAX_VALUE,Number.MAX_VALUE),0);
eq(range.pointerValue('f64',{...extremeGeometry,localX:-10},-Number.MAX_VALUE,Number.MAX_VALUE),-Number.MAX_VALUE);
eq(range.pointerValue('f64',{...extremeGeometry,localX:40},-Number.MAX_VALUE,Number.MAX_VALUE),Number.MAX_VALUE);
for (const [kind,min,max] of [['i64',0,1],['i32',0,0.5],['i32',-2147483649,0],['i32',0,2147483648],
  ['f32',0,Number.MAX_VALUE],['f64',1,1],['f64',2,1],['f64',0,Infinity]]) {
  eq(range.pointerValue(kind,pointerGeometry,min,max),null);
}
const redSnapshot = Object.freeze({argb:0x80ff0000|0,rainbow:true,supportsAlpha:true});
const opaqueSnapshot = Object.freeze({argb:0xffff0000|0,rainbow:false,supportsAlpha:false});
const colorPointer = (channel,geometry,...options)=>colorControl.pointerProposal(redSnapshot,channel,0,geometry,...options);
eq(colorPointer('hue',extremeGeometry),{argb:0x8000ffff|0,rainbow:true});
eq(colorPointer('hue',{...extremeGeometry,localX:20}),{argb:redSnapshot.argb,rainbow:true});
eq(colorPointer('alpha',pointerGeometry),{argb:0x40ff0000|0,rainbow:true});
eq(colorPointer('alpha',pointerGeometry,'y',true),{argb:0x33ff0000|0,rainbow:true});
eq(colorPointer('area',{...pointerGeometry,localX:0,localY:0}),{argb:0x80ffffff|0,rainbow:true});
eq(colorPointer('area',{...pointerGeometry,localX:20,localY:10}),{argb:0x80000000|0,rainbow:true});
eq(colorControl.pointerProposal({...redSnapshot,argb:0x80808080|0},'area',120,
  {...pointerGeometry,localX:20,localY:0}),{argb:0x8000ff00|0,rainbow:true});
eq(colorControl.pointerProposal(opaqueSnapshot,'alpha',0,pointerGeometry),null);
eq(colorControl.pointerProposal(opaqueSnapshot,'hue',0,extremeGeometry),{argb:0xff00ffff|0,rainbow:false});
eq(colorControl.pointerProposal({...redSnapshot,supportsAlpha:false},'hue',0,pointerGeometry),null);
eq(colorControl.pointerProposal({...redSnapshot,argb:0xffffffff},'area',0,pointerGeometry),null);
eq(colorControl.pointerProposal(redSnapshot,'hue',NaN,pointerGeometry),null);
eq(colorControl.pointerProposal(redSnapshot,'area',0,{...pointerGeometry,height:0}),null);
eq(colorPointer('area',pointerGeometry,'y'),null);
// Reuse existing transaction and gradient proposal lowering; no new input or model authority.
eq(settingControl.dragScalar({...updating,event:dragEvent('dragUpdate',{localX:5})},'i32',p=>
  range.pointerValue('i32',p.event,0,40))[5],10);
const colorDrag = {...updating,committed:redSnapshot,display:redSnapshot,event:dragEvent('dragUpdate')};
eq(settingControl.dragComposite(colorDrag,'color',p=>colorControl.pointerProposal(p.committed,'hue',0,p.event))[5],
  [0x8000ffff|0,true]);
eq(settingControl.dragComposite(colorDrag,'color',p=>colorControl.pointerProposal(p.committed,'alpha',0,
  {...p.event,width:0}))[5],null);
const gradientPointer = p=>settingControl.dragComposite(p,'gradient',v=>{
  const position=range.pointerFraction(v.event);
  return position===null?null:settings.gradientProposal(v.committed,{type:'move',id:'left',position});
});
eq(gradientPointer({...dragGradient,event:dragEvent('dragUpdate',{localX:-5})})[5][2][1],['left',0,-2,false]);
eq(gradientPointer({...dragGradient,event:dragEvent('dragUpdate',{width:0})})[5],null);
// Numeric editor tokens are explicit, bounded and never rounded through Number for i64.
for (const [kind, token, expected] of [
  ['i32','-2147483648',-2147483648],['i32','+0002147483647',2147483647],
  ['i32','2147483648',null],['i32','-2147483649',null],['i32','-0',0],
  ['i64','9007199254740991',9007199254740991],['i64','9007199254740992',9007199254740992n],
  ['i64','-9007199254740992',-9007199254740992n],['i64','9223372036854775807',9223372036854775807n],
  ['i64','-9223372036854775808',-9223372036854775808n],['i64','9223372036854775808',null],
  ['i64','-9223372036854775809',null],['i64','+'+'0'.repeat(100)+'42',42],
  ['i64','9'.repeat(1000),null],['i64','-000',0],['f32','0.1',Math.fround(0.1)],
  ['f32','3.5e38',null],['f64','1.7976931348623157e308',Number.MAX_VALUE],['f64','1e309',null],
  ['f64','-.5',-0.5],['f64','1.',1],['f64','+1e-2',0.01],['f32','-1e-100',0],
  ['f64','0'.repeat(65537),null],['boolean','1',null],['i32',42,null]
]) eq(range.parseValue(kind,token),expected);
for (const token of ['', '+', '-', '.', '1e', '1e+', 'NaN', 'Infinity', '0x10', '0b1', '1,5',
  ' 1', '1 ', '1\n', '1\r', '１２', '1_000', '1a', '1.2.3']) {
  for (const kind of ['i32','i64','f32','f64']) eq(range.parseValue(kind,token),null);
}
for (const token of ['1.0','1e0','.5']) for (const kind of ['i32','i64']) eq(range.parseValue(kind,token),null);
// An explicit range is selected on the exact current text, not an earlier rendered string.
const {textField} = await import(new URL('text-field.js', api));
const replaceText = textField.replaceSelection;
eq(replaceText('a😀b',{start:1,end:3},'界'),'a界b');
eq(replaceText('a😀b',{start:3,end:3},'界'),'a😀界b');
eq(replaceText('a😀b',{start:1,end:3},''),'ab');
eq(replaceText('a😀b',{start:2,end:2},'x'),null);
eq(replaceText('a😀b',{start:1,end:2},''),null);
eq(replaceText('a😀b',{start:2,end:3},''),null);
eq(replaceText('abc',{start:0,end:3},'',0),'');
eq(replaceText('abc',{start:1,end:3},'d',2),'ad');
eq(replaceText('abc',{start:1,end:2},'😀',3),null);
eq(replaceText('a',{start:1,end:1},'\ud800'),null);
eq(replaceText('\udc00',{start:0,end:1},'x'),null);
eq(replaceText('a',{start:0,end:0},'😀',3),'😀a');
eq(replaceText('a'.repeat(65536),{start:65535,end:65536},'b'),'a'.repeat(65535)+'b');
eq(replaceText('a'.repeat(65536),{start:0,end:0},'b'),null);
for (const selection of [null, [], {}, {start:-1,end:0},{start:1,end:0},{start:0,end:4},
  {start:0.5,end:1},{start:NaN,end:1},{start:'0',end:1}]) eq(replaceText('abc',selection,'x'),null);
for (const limit of [-1,65537,1.5,NaN,'3']) eq(replaceText('abc',{start:0,end:3},'x',limit),null);
// Compose policies with focused routing, which owns phase checks and native correlation.
const numericEdit = {...textActive,committed:1n,display:1n};
const numericInput = (token)=>settingControl.focusedScalar({...numericEdit,event:focusedText(token)},'i64',p=>
  ({type:'preview',value:range.parseValue('i64',p.event.text)}));
eq(numericInput('9223372036854775807')[5],9223372036854775807n);
eq(numericInput('-')[5],null);
const textProposal = settingControl.focusedScalar({...textActive,display:'a😀b',event:focusedText('界')},'text',p=>
  ({type:'preview',value:replaceText(p.display,{start:1,end:3},p.event.text)}));
eq(textProposal[5],'a界b');
// The scalar toggle/group catalog uses the same primary-root contract as composite members.
const rawCatalogButton = ui.component('RawCatalogAudit',{},(p,s)=>ui.button({
  key:s.key,interactive:true,disabled:p.disabled,onClick:p.onClick,
  stateValues:{disabled:p.disabled,selected:p.selected},
  children:p.inject ? ui.button({onClick:'injected'}) : ui.text({text:'label',interactive:false,pointerEvents:'none'})
}));
const auditToggle = settingControl.defineToggle(1,{},(p,_s,c)=>rawCatalogButton({key:'toggle',...c,inject:p.inject}));
const auditGroup = settingControl.defineGroup(1,{},(p,_s,c)=>rawCatalogButton({...c,inject:p.inject}));
const auditGroupState = catalog({a:false},{optionAccess:{a:'WRITABLE'}});
let admittedGroupMember;
const MutatingGroup = settingControl.defineGroup(1,{},(_p,_s,c)=>{
  const node=rawCatalogButton(c);
  if(c.key==='a') admittedGroupMember=node;
  else admittedGroupMember.key=rawCatalogButton({...c,key:'replacement'}).key;
  return node;
});
bad(()=>MutatingGroup({key:'mutating-group',state:catalog({a:false,b:true},
  {optionAccess:{a:'WRITABLE',b:'WRITABLE'}}),options:['a','b'],reasons:{}}));
const auditShells = [
  (inject=false)=>auditToggle({key:'audit-toggle',state:catalog(false),inject}),
  (inject=false)=>auditGroup({key:'audit-group',state:auditGroupState,options:['a'],reasons:{},inject})
];
for(const make of auditShells) {
  eq(make().children.length,1);
  bad(()=>make(true));
  bad(()=>ui.modify(make(),n=>{n.children[0].children.push(ui.button({onClick:'injected'}));return n;}));
  bad(()=>ui.modify(make(),n=>{n.children[0].foreignAction='injected';return n;}));
  eq(ui.modify(make(),ui.styleModifier({width:42})).style.width,42);
}
// All active commands consume a sequence strictly after Begin, not just focused input.
for(const [editId,sequence] of [[3,3],[3n,2],[boundary,BigInt(boundary)],
  [BigInt(boundary)+1n,boundary],[(1n<<63n)-1n,(1n<<63n)-1n]]) {
  const p={...updating,editId,sequence};
  eq(settingControl.previewScalar(p,'i32',1),null);
  eq(settingControl.previewComposite({...p,committed:semantic,display:semantic},'color',semantic),null);
  eq(settingControl.commitEdit({...p,event:dragEvent('dragEnd')}),null);
  eq(settingControl.cancelEdit({...p,event:dragEvent('dragEnd')}),null);
  eq(settingControl.dragScalar(p,'i32',()=>{throw Error('invalid sequence invoked proposal');}),null);
}
const mixedUpdate={...updating,editId:boundary,sequence:BigInt(boundary)+1n};
eq(settingControl.previewScalar(mixedUpdate,'i32',1),['preview',mixedUpdate.bindingId,mixedUpdate.sequence,boundary,'i32',1]);
console.log(`color control: ${checks} checks`);
