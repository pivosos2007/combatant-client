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
const groupAction = '@mounted.1.settingEdit:a';
for (const invalid of [{writable:undefined},{writable:1},{editing:undefined},{editing:0},
  {editing:true,writable:false},{display:[true]},{optionAccess:['WRITABLE']},
  {display:Object.create({a:true})},{optionAccess:Object.create({a:'WRITABLE'})}]) {
  assert.equal(settings.groupOption({...state,...invalid},'a',groupAction),null);
}
assert.equal(settings.groupOption({...state,display:[true],optionAccess:{0:'WRITABLE'}},'0',groupAction),null);
assert.equal(settings.groupOption({...state,display:{0:true},optionAccess:['WRITABLE']},'0',groupAction),null);
assert.equal(settingControl.optionAccess({...state,writable:undefined},'a'),'UNAVAILABLE');
assert.deepEqual(settings.groupOption({...state,editing:true},'a',groupAction),
  {selected:true,disabled:true,onClick:groupAction,access:'WRITABLE'});
assert.deepEqual(settings.groupOption({...state,writable:false},'a',groupAction),
  {selected:true,disabled:true,onClick:groupAction,access:'GROUP_READ_ONLY'});
assert.equal(settings.read('boolean',{available:false,writable:false,editing:false}),null);
const proposal = settingControl.toggleOption({writable:true,editing:false,committed:{a:true,b:false},
  bindingId:9007199254740993n,sequence:2,revision:1,editId:0,event:{type:'pointerClick',button:0,action:'@mounted.1.settingEdit:a'}},'a');
assert.deepEqual(proposal,['apply',9007199254740993n,2,1,'boolean-group',[['a',false],['b',false]]]);
assert.throws(()=>settingControl.action(1,'a\u0000'),TypeError);
assert.throws(()=>settingControl.action(256,'a'),RangeError);
assert.throws(()=>settingControl.action(1,'a '),TypeError);
const Toggle = settingControl.defineToggle(1, {}, (props, scope, controlled) =>
  Checkbox({key:'toggle',...controlled}));
const scalar = (display, writable = true, editing = false) => ({available:true, writable, editing,
  revision:1, committed:display, display});
const bootstrap = Toggle({key:'first', state:null});
assert.equal(bootstrap.children.length,0);
assert.equal(bootstrap.props.interactive,false);
assert.equal(bootstrap.props.pointerEvents,'none');
assert.deepEqual(bootstrap.events,{});
const first = Toggle({key:'first',state:scalar(false)});
const second = Toggle({key:'second',state:scalar(true)});
assert.equal(first.key,bootstrap.key);
assert.notEqual(first.key,second.key);
assert.equal(first.children[0].props.stateValues.selected,false);
assert.equal(second.children[0].props.stateValues.selected,true);
assert.equal(first.children[0].events.click,'@mounted.1.settingEdit:toggle');
assert.equal(Toggle({key:'first',state:scalar(true,false)}).children[0].props.disabled,true);
assert.equal(Toggle({key:'first',state:scalar(true,true,true)}).children[0].props.disabled,true);
const redacted = Toggle({key:'first',state:{available:false,writable:false,editing:false}});
assert.equal(redacted.key,bootstrap.key);
assert.equal(redacted.children.length,0);
const replaced = Toggle({key:'replacement',state:scalar(true)});
assert.notEqual(replaced.key,first.key);
const Broken = settingControl.defineToggle(1, {}, (props, scope, controlled) =>
  Checkbox({key:'toggle',...controlled,selected:!controlled.selected}));
assert.throws(()=>Broken({key:'first',state:scalar(false)}),TypeError);
assert.throws(()=>settingControl.defineToggle(1,{state:null},()=>null),TypeError);
const callback = {writable:true,editing:false,committed:true,display:true,
  bindingId:9007199254740993n,sequence:9007199254740995n,revision:9007199254740997n,editId:0n,
  event:{type:'pointerClick',button:0,action:'@mounted.1.settingEdit:toggle'}};
assert.deepEqual(settingControl.toggleBoolean(callback),
  ['apply',9007199254740993n,9007199254740995n,9007199254740997n,'boolean',false]);
for (const invalid of [{writable:false},{editing:true},{sequence:0},{bindingId:9007199254740992},
  {revision:-1},{bindingId:1n<<63n},{committed:1},
  {event:{...callback.event,button:1}}, {event:{...callback.event,action:'other:toggle'}},
  {event:{...callback.event,action:'@mounted.256.settingEdit:toggle'}},
  {event:{...callback.event,action:'@mounted.1.settingEdit:other'}}]) {
  assert.equal(settingControl.toggleBoolean({...callback,...invalid}),null);
}
assert.equal(settingControl.toggleOption({...callback,committed:{a:true},event:{...callback.event,action:'other:a'}},'a'),null);
const reasons = {MODEL_READ_ONLY:'Model restriction',HOST_READ_ONLY:'Host restriction',GROUP_READ_ONLY:'Group restriction'};
const seen = [];
const CatalogGroup = settingControl.defineGroup(1, {}, (props, scope, member) => {
  seen.push(member);
  return Checkbox({key:member.key,selected:member.selected,disabled:member.disabled,onClick:member.onClick});
});
const groupState = {available:true,writable:true,editing:false,
  committed:{a:true,b:false,c:true},display:{a:true,b:false,c:true},
  optionAccess:{a:'WRITABLE',b:'MODEL_READ_ONLY',c:'HOST_READ_ONLY'}};
const groupProps = {key:'group-one',state:groupState,options:['a','hidden','b','c'],reasons};
const emptyGroup = CatalogGroup({...groupProps,state:null});
assert.equal(emptyGroup.children.length,0);
const mountedGroup = CatalogGroup(groupProps);
assert.equal(emptyGroup.key,mountedGroup.key);
assert.equal(mountedGroup.children.length,3);
assert.deepEqual(seen.map(x=>[x.key,x.selected,x.disabled,x.readOnly,x.reason]),[
  ['a',true,false,false,null],['b',false,true,true,reasons.MODEL_READ_ONLY],['c',true,true,true,reasons.HOST_READ_ONLY]]);
assert.equal(mountedGroup.children[0].events.click,'@mounted.1.settingEdit:a');
const reordering = CatalogGroup({...groupProps,options:['c','b','a']});
assert.equal(reordering.key,mountedGroup.key);
assert.deepEqual(reordering.children.map(x=>x.key),mountedGroup.children.map(x=>x.key).reverse());
assert.notEqual(CatalogGroup({...groupProps,key:'group-two'}).key,mountedGroup.key);
assert.equal(CatalogGroup({...groupProps,state:{available:false,writable:false,editing:false}}).key,mountedGroup.key);
assert.equal(CatalogGroup({...groupProps,state:{available:false,writable:false,editing:false}}).children.length,0);
seen.length=0;
CatalogGroup({...groupProps,state:{...groupState,writable:false}});
assert.equal(seen[0].access,'GROUP_READ_ONLY');
assert.equal(seen[0].reason,reasons.GROUP_READ_ONLY);
seen.length=0;
CatalogGroup({...groupProps,state:{...groupState,editing:true}});
assert.equal(seen[0].disabled,true);
assert.equal(seen[0].readOnly,false);
assert.equal(seen[0].reason,null);
assert.throws(()=>CatalogGroup({...groupProps,options:['a','a']}),TypeError);
assert.throws(()=>CatalogGroup({...groupProps,reasons:{}}),TypeError);
assert.equal(CatalogGroup({...groupProps,state:{...groupState,editing:undefined}}).children.length,0);
const WrongMemberKey=settingControl.defineGroup(1,{},(props,scope,member)=>
  Checkbox({key:'index',selected:member.selected,disabled:member.disabled,onClick:member.onClick}));
assert.throws(()=>WrongMemberKey(groupProps),TypeError);
assert.throws(()=>CatalogGroup({...groupProps,modifiers:[node=>({...node,children:[]})]}),TypeError);
assert.throws(()=>CatalogGroup({...groupProps,modifiers:[node=>({...node,children:node.children.map((child,i)=>i===0?
  {...child,props:{...child.props,disabled:true}}:child)})]}),TypeError);
// A parent modifier may style the shell, but not silently substitute an activation owner.
const copyMember = node => ({...node, children: node.children.map(child => ({...child}))});
assert.throws(()=>CatalogGroup({...groupProps,modifiers:[copyMember]}),TypeError);
assert.throws(()=>Toggle({key:'first',state:scalar(false),modifiers:[copyMember]}),TypeError);
for (const props of [{disabled:true},{stateValues:{disabled:true}},{stateValues:{disabled:1}}]) {
  const disableShell = node => ({...node,props:{...node.props,...props}});
  assert.throws(()=>CatalogGroup({...groupProps,modifiers:[disableShell]}),TypeError);
  assert.throws(()=>Toggle({key:'first',state:scalar(false),modifiers:[disableShell]}),TypeError);
}
const styleShell = node => ({...node,class:'catalog-shell'});
assert.equal(CatalogGroup({...groupProps,modifiers:[styleShell]}).class,'catalog-shell');
// Even the initial presentation must expose the same disabled signal as the native root.
const Contradictory = settingControl.defineToggle(1, {}, (props, scope, controlled) => {
  const node = Checkbox({key:'toggle',...controlled});
  return {...node,props:{...node.props,stateValues:{...node.props.stateValues,disabled:!controlled.disabled}}};
});
assert.throws(()=>Contradictory({key:'first',state:scalar(false)}),TypeError);
const groupCallback = {...callback,committed:{a:false,b:true,c:false},display:{a:false,b:true,c:false},
  event:{...callback.event,action:'@mounted.1.settingEdit:b'}};
assert.deepEqual(settingControl.toggleGroupOption(groupCallback),
  ['apply',callback.bindingId,callback.sequence,callback.revision,'boolean-group',[['a',false],['b',false],['c',false]]]);
assert.equal(settingControl.toggleGroupOption({...groupCallback,event:{...groupCallback.event,action:'@mounted.1.settingEdit:hidden'}}),null);
assert.equal(settingControl.toggleGroupOption({...groupCallback,committed:[true,false],event:{...groupCallback.event,action:'@mounted.1.settingEdit:0'}}),null);
assert.equal(settingControl.toggleGroupOption({...groupCallback,writable:false}),null);
// Typed scalar callbacks exercise the existing wire, without a second transaction state store.
const scalarCallback = (value, event, patch = {}) => ({...callback, committed:value, display:value,
  event:{action:'@mounted.settingEdit', ...event}, ...patch});
const click = {type:'pointerClick',button:0};
const keyDown = {type:'keyDown',physicalKey:1,shortcutKey:1,modifiers:0,repeat:false};
const textInput = {type:'textInput',text:'\u{1f642}'};
const drag = type => ({type,button:0,x:10,y:20,localX:10,localY:20,width:100,height:40});
const ids = [callback.bindingId,callback.sequence,callback.revision];
const apply = (kind,value,event=click) => settingControl.applyScalar(scalarCallback(value,event),kind,value);
for (const [kind,value] of [['boolean',true],['i32',-2147483648],['i32',2147483647],['i64',-(1n<<63n)],
  ['i64',(1n<<63n)-1n],['i64',9007199254740993n],['f32',0.1],['f64',Number.MAX_VALUE],['text',''],['text','\ud800']]) {
  assert.deepEqual(apply(kind,value),['apply',...ids,kind,value]);
}
assert.deepEqual(apply('text',textInput.text,textInput),['apply',...ids,'text',textInput.text]);
assert.deepEqual(apply('i32',7,keyDown),['apply',...ids,'i32',7]);
for (const [kind,invalid,valid] of [['boolean',1,true],['i32',2147483648,1],['i32',1.25,1],
  ['i64',9007199254740992,1n],['i64',1n<<63n,1n],['i64',-(1n<<63n)-1n,1n],
  ['f32',Number.MAX_VALUE,0],['f32',NaN,0],['f64',Infinity,0],['text','x'.repeat(65537),''],['text',null,'']]) {
  assert.equal(settingControl.applyScalar(scalarCallback(valid,click),kind,invalid),null);
  const active = scalarCallback(valid,drag('dragUpdate'),{editing:true,editId:callback.sequence,
    sequence:callback.sequence+1n});
  assert.deepEqual(settingControl.previewScalar(active,kind,invalid),
    ['preview',callback.bindingId,callback.sequence+1n,callback.sequence,kind,null]);
}
assert.deepEqual(apply('text','x'.repeat(65536)),['apply',...ids,'text','x'.repeat(65536)]);
assert.equal(apply('unknown',1),null);
assert.equal(apply('i32',1,drag('dragBegin')),null);
assert.equal(settingControl.applyScalar(scalarCallback(true,click),'i32',1),null);
const begin = scalarCallback(0.5,drag('dragBegin'));
assert.deepEqual(settingControl.beginEdit(begin),['begin',...ids]);
assert.equal(settingControl.beginEdit({...begin,event:drag('dragUpdate')}),null);
assert.equal(settingControl.beginEdit({...begin,editId:1}),null);
const editId = callback.sequence;
const update = scalarCallback(0.5,drag('dragUpdate'),{editing:true,editId,sequence:editId+1n});
assert.deepEqual(settingControl.previewScalar(update,'f32',0.75),['preview',callback.bindingId,editId+1n,editId,'f32',0.75]);
assert.deepEqual(settingControl.previewScalar(update,'f32',null),['preview',callback.bindingId,editId+1n,editId,'f32',null]);
assert.equal(settingControl.previewScalar({...update,editId:0},'f32',1),null);
assert.equal(settingControl.previewScalar({...update,editing:false},'f32',1),null);
assert.equal(settingControl.previewScalar({...update,event:begin.event},'f32',1),null);
assert.equal(settingControl.previewScalar(update,'unknown',1),null);
assert.equal(settingControl.commitEdit(update),null);
const end = scalarCallback(0.5,drag('dragEnd'),{editing:true,editId,sequence:editId+2n});
assert.deepEqual(settingControl.commitEdit(end),['commit',callback.bindingId,editId+2n,editId]);
assert.deepEqual(settingControl.cancelEdit(end),['cancel',callback.bindingId,editId+2n,editId]);
assert.equal(settingControl.commitEdit({...end,writable:false}),null);
assert.equal(settingControl.cancelEdit({...end,editId:0n}),null);
assert.equal(settingControl.beginEdit(end),null);
for (const action of ['@mounted.0.settingEdit','@mounted.256.settingEdit','@mounted.settingEdit\n',
  '@mounted.settingEdit:bad ','@mounted.settingEdit:','@mounted.other','other']) {
  assert.equal(settingControl.applyScalar(scalarCallback(1,{...click,action}),'i32',2),null);
}
assert.equal(settingControl.applyScalar(scalarCallback(1,{...click,button:1}),'i32',2),null);
assert.deepEqual(settingControl.applyScalar(scalarCallback(1,{...click,action:'@mounted.2.settingEdit:pick'}),'i32',2),
  ['apply',...ids,'i32',2]);
// Native A1 CLICK keyboard activation must use the same authoritative A2 helpers.
const activation = {type:'activate',physicalKey:40,shortcutKey:40,modifiers:0,width:100,height:40};
const keyboardToggle = {...callback,event:{...activation,action:callback.event.action}};
assert.deepEqual(settingControl.toggleBoolean(keyboardToggle),settingControl.toggleBoolean(callback));
const keyboardGroup = {...groupCallback,event:{...activation,action:groupCallback.event.action}};
assert.deepEqual(settingControl.toggleGroupOption(keyboardGroup),settingControl.toggleGroupOption(groupCallback));
assert.deepEqual(settingControl.toggleOption(keyboardGroup,'b'),settingControl.toggleOption(groupCallback,'b'));
assert.deepEqual(settingControl.applyScalar(scalarCallback(1,activation),'i32',2),['apply',...ids,'i32',2]);
assert.equal(settingControl.beginEdit(scalarCallback(1,activation)),null);
assert.equal(settingControl.previewScalar(scalarCallback(1,activation,{editing:true,editId:1}),'i32',2),null);
assert.equal(settingControl.commitEdit(scalarCallback(1,activation,{editing:true,editId:1})),null);
assert.equal(settingControl.toggleBoolean({...keyboardToggle,writable:false}),null);
assert.equal(settingControl.toggleGroupOption({...keyboardGroup,event:{...keyboardGroup.event,action:'other:b'}}),null);
// The actual shared slider kit is mounted through a single SettingControl route, not a CLICK shell.
const { slider } = await import(new URL('slider.js', api));
const sliderSamples = [];
const SliderKit = slider.define('MountedRange', {present: (props, projection) => {
  sliderSamples.push({value:props.value, fraction:projection.fraction, editing:props.editing,
    readOnly:props.readOnly, disabled:props.disabled});
  return {children:ui.text(String(props.value))};
}});
const CatalogSlider = settingControl.defineSlider('double', 1, {}, (props, scope, controlled) =>
  SliderKit({key:'range', ...controlled}));
const sliderProps = {key:'amount',min:0,max:10};
const sliderOwner = '@component:14:SettingControl:6:amount:';
const emptySlider = CatalogSlider({...sliderProps,state:null});
assert.equal(emptySlider.key,sliderOwner);
assert.equal(emptySlider.props.disabled,true);
assert.equal(emptySlider.props.interactive,false);
assert.equal(emptySlider.props.pointerEvents,'none');
assert.equal(emptySlider.events.click,'@mounted.settingEdit');
assert.equal(emptySlider.children.length,0);
assert.equal(sliderSamples.length,0);
const numericState = {available:true,writable:true,editing:false,revision:1,committed:3,display:3};
const mountedSlider = CatalogSlider({...sliderProps,state:numericState});
assert.equal(mountedSlider.key,sliderOwner+'@component:12:MountedRange:5:range:');
assert.equal(mountedSlider.events.click,'@mounted.1.settingEdit');
assert.equal(mountedSlider.props.disabled,false);
assert.deepEqual(sliderSamples.at(-1),{value:3,fraction:.3,editing:false,readOnly:false,disabled:false});
const draftSlider = CatalogSlider({...sliderProps,state:{...numericState,editing:true,display:8}});
assert.equal(draftSlider.key,mountedSlider.key);
assert.equal(draftSlider.props.disabled,false);
assert.deepEqual(sliderSamples.at(-1),{value:8,fraction:.8,editing:true,readOnly:false,disabled:false});
const lockedSlider = CatalogSlider({...sliderProps,state:{...numericState,writable:false}});
assert.equal(lockedSlider.key,mountedSlider.key);
assert.equal(lockedSlider.props.disabled,true);
assert.equal(sliderSamples.at(-1).readOnly,true);
const fixedSlider = CatalogSlider({...sliderProps,min:3,max:3,state:numericState});
assert.equal(fixedSlider.props.disabled,true);
assert.equal(sliderSamples.at(-1).readOnly,false);
const redactedSlider = CatalogSlider({...sliderProps,state:{available:false,writable:false,editing:false}});
assert.equal(redactedSlider.key,emptySlider.key);
assert.equal(redactedSlider.children.length,0);
assert.equal(sliderSamples.length,4);
assert.notEqual(CatalogSlider({...sliderProps,key:'other',state:numericState}).key,mountedSlider.key);
assert.throws(()=>CatalogSlider({...sliderProps,min:20,state:numericState}),TypeError);
assert.throws(()=>CatalogSlider({...sliderProps,max:Infinity,state:numericState}),TypeError);
assert.throws(()=>settingControl.defineSlider('long',1,{},()=>null),TypeError);
assert.throws(()=>settingControl.defineSlider('double',1,{min:0},()=>null),TypeError);
const BrokenSlider = settingControl.defineSlider('double',1,{},(props,scope,controlled)=>
  SliderKit({key:'range',...controlled,onClick:'foreign.action'}));
assert.throws(()=>BrokenSlider({...sliderProps,state:numericState}),TypeError);
assert.throws(()=>CatalogSlider({...sliderProps,state:null,modifiers:[node=>({...node,
  props:{...node.props,disabled:false}})]}),TypeError);
assert.throws(()=>CatalogSlider({...sliderProps,state:numericState,modifiers:[node=>({...node,
  events:{...node.events,click:'foreign.action'}})]}),TypeError);
// Text mode uses one focus/keyboard/text route, not a second local editor or CLICK-only shell.
const { textField } = await import(new URL('text-field.js', api));
const textSamples = [];
const TextKit = textField.define('MountedText', {present: props => {
  textSamples.push({value:props.value,text:props.text,editing:props.editing,
    readOnly:props.readOnly,disabled:props.disabled});
  return {children:ui.text(props.text)};
}});
const CatalogText = settingControl.defineTextField(1, {}, (props, scope, controlled) =>
  TextKit({key:'editor', ...controlled}));
const textOwner = '@component:14:SettingControl:4:name:';
const textBootstrap = CatalogText({key:'name',state:null});
assert.equal(textBootstrap.key,textOwner);
assert.equal(textBootstrap.props.disabled,true);
assert.equal(textBootstrap.props.interactive,false);
assert.equal(textBootstrap.events.click,'@mounted.settingEdit');
assert.equal(textBootstrap.children.length,0);
assert.equal(textSamples.length,0);
const nameState = {available:true,writable:true,editing:false,revision:0,committed:'a',display:'a'};
const textMounted = CatalogText({key:'name',state:nameState});
assert.equal(textMounted.key,textOwner+'@component:11:MountedText:6:editor:');
assert.equal(textMounted.events.click,'@mounted.1.settingEdit');
assert.equal(textMounted.props.disabled,false);
assert.deepEqual(textSamples.at(-1),{value:'a',text:'a',editing:false,readOnly:false,disabled:false});
const nameDraft = CatalogText({key:'name',state:{...nameState,editing:true,display:'a😀'}});
assert.equal(nameDraft.key,textMounted.key);
assert.equal(nameDraft.props.disabled,false);
assert.deepEqual(textSamples.at(-1),{value:'a',text:'a😀',editing:true,readOnly:false,disabled:false});
CatalogText({key:'name',state:{...nameState,editing:true,display:''}});
assert.equal(textSamples.at(-1).text,'');
const nameLocked = CatalogText({key:'name',state:{...nameState,writable:false}});
assert.equal(nameLocked.props.disabled,true);
assert.equal(textSamples.at(-1).readOnly,true);
const nameRedacted = CatalogText({key:'name',state:{available:false,writable:false,editing:false}});
assert.equal(nameRedacted.key,textOwner);
assert.equal(nameRedacted.children.length,0);
assert.equal(textSamples.length,4);
const oversized = 'x'.repeat(65537);
assert.equal(CatalogText({key:'name',state:{...nameState,committed:oversized,display:oversized}}).children.length,0);
assert.equal(textSamples.length,4);
assert.notEqual(CatalogText({key:'otherName',state:nameState}).key,textMounted.key);
assert.throws(()=>CatalogText({key:'name',state:{...nameState,display:1}}),TypeError);
assert.throws(()=>settingControl.defineTextField(1,{text:'fake'},()=>null),TypeError);
const BadText = settingControl.defineTextField(1,{},(props,scope,controlled)=>
  TextKit({key:'editor',...controlled,onFocus:'foreign.action'}));
assert.throws(()=>BadText({key:'name',state:nameState}),TypeError);
assert.throws(()=>CatalogText({key:'name',state:nameState,modifiers:[node=>({...node,
  events:{...node.events,click:'foreign.action'}})]}),TypeError);
assert.throws(()=>CatalogText({key:'name',state:null,modifiers:[node=>({...node,
  props:{...node.props,disabled:false}})]}),TypeError);
// A custom semantic kit need not use control.defineButton. Catalog guards still apply.
const RawKit = ui.component('RawSettingKit', {}, (props, scope) => ui.button({
  key: scope.key, interactive: true, disabled: props.disabled,
  stateValues: {disabled: props.disabled}, onClick: props.onClick ?? props.onFocus,
  children: ui.text({text:'value', interactive:false, pointerEvents:'none'})
}));
const rawSlider = settingControl.defineSlider('double',1,{},(_props,_scope,c)=>RawKit({key:'raw',...c}));
const rawText = settingControl.defineTextField(1,{},(_props,_scope,c)=>RawKit({key:'raw',...c}));
for (const make of [
  () => rawSlider({...sliderProps,state:numericState}),
  () => rawText({key:'name',state:nameState}),
]) {
  const styled = ui.modify(make(),ui.styleModifier({width:120}),ui.styleModifier({height:24}));
  assert.equal(styled.style.width,120);
  assert.equal(styled.style.height,24);
  for (const modifier of [
    n=>({...n,events:{...n.events,click:'foreign.action'}}),
    n=>({...n,props:{...n.props,disabled:true,stateValues:{disabled:true}}}),
    n=>({...n,props:{...n.props,stateSource:'parent'}}),
    n=>({...n,onClick:'foreign.action'}),
    n=>{n.children.push(ui.button({onClick:'injected'}));return n;},
  ]) assert.throws(()=>ui.modify(make(),modifier),TypeError);
}
// The prior kit guard still protects state/motion identity even when the catalog flags agree.
assert.throws(()=>ui.modify(CatalogSlider({...sliderProps,state:numericState}),n=>({
  ...n,props:{...n.props,stateValues:{...n.props.stateValues}}
})),TypeError);

const genericKit = settingControl.defineKit(1,{},(_p,_s,action)=>
  RawKit({key:'raw',disabled:false,onClick:action}));
assert.throws(()=>ui.modify(genericKit({key:'generic'}),n=>({
  ...n,events:{...n.events,click:'foreign.action'}
})),TypeError);
const RawShell = ui.component('RawShell',{},(_p,s)=>ui.row({
  key:s.key,interactive:false,pointerEvents:'none'
}));
const genericShell = settingControl.defineActions({},()=>RawShell({key:'raw'}));
assert.throws(()=>ui.modify(genericShell({key:'generic'}),n=>({
  ...n,props:{...n.props,interactive:true}
})),TypeError);
console.log('setting catalog integration passed');

// A modifier cannot rewrite an existing kit identity or inject input into its decoration.
for (const modifier of [
  n=>{n.children[0].key='@component:6:Member:1:z:';return n;},
  n=>{n.children[0].children.push(ui.button({onClick:'injected'}));return n;},
  n=>({...n,onClick:'injected'}),
]) {
  assert.throws(()=>CatalogGroup({...groupProps,modifiers:[modifier]}),TypeError);
  assert.throws(()=>ui.modify(CatalogGroup(groupProps),modifier),TypeError);
  const Outer=ui.component('catalog-outer',{},()=>CatalogGroup(groupProps));
  assert.throws(()=>Outer({key:'outer',modifiers:[modifier]}),TypeError);
}
