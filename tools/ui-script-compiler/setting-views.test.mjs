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

let count = 0;
function eq(a, b) { assert.deepEqual(a, b); count++; }
function bad(fn) { assert.throws(fn, TypeError); count++; }
function view(value, revision = 0, writable = true) {
  return Object.freeze({ revision, committed: value, display: value, editing: false, writable });
}
const values = {
  boolean: [true, false], string: ['', '😀', 'text\n'], int: [-2147483648, 0, 2147483647],
  long: [Number.MIN_SAFE_INTEGER, Number.MAX_SAFE_INTEGER, -(1n << 63n), (1n << 63n) - 1n],
  float: [-0, Math.fround(0.1), Math.fround(3.4028234663852886e38), Math.fround(2 ** -149)],
  double: [-0, 0.1, Number.MAX_VALUE, Number.MIN_VALUE],
};
for (const [kind, samples] of Object.entries(values)) {
  eq(settings.read(kind, null), null);
  for (const value of samples) {
    const v = view(value);
    eq(settings.read(kind, v) === v, true);
    eq(settings.read(kind, v).display, value);
  }
  for (const v of [undefined, [], false, {}, { ...view(samples[0]), writable: 1 },
    { ...view(samples[0]), editing: true, writable: false }]) bad(() => settings.read(kind, v));
}
for (const rev of [-1, -1n, 2 ** 53, 1n << 63n, NaN, Infinity, '0', 0.5]) {
  bad(() => settings.read('boolean', view(false, rev)));
}
for (const [kind, invalid] of Object.entries({ boolean:[0,'false'], string:[1,null],
  int:[1.1,2147483648,-2147483649,NaN], long:[2**53,1n<<63n,0.2],
  float:[0.1,Infinity,Number.MIN_VALUE,Number.MAX_VALUE], double:[NaN,Infinity,1n] })) {
  for (const value of invalid) bad(() => settings.read(kind, view(value)));
}
bad(() => settings.read('constructor', null));
bad(() => settings.read('int', {...view(1),display:2}));
eq(settings.read('int', {...view(1),display:2,editing:true}).display, 2);
eq(settings.toggle(null, 'toggle'), null);
eq(settings.toggle(view(false), 'toggle'), {selected:false,disabled:false,onClick:'@mounted.toggle:0'});
eq(settings.toggle(view(true,9007199254740993n), 'toggle',1),
  {selected:true,disabled:false,onClick:'@mounted.1.toggle:9007199254740993'});
eq(settings.toggle(view(true, (1n<<63n)-1n, false), 'toggle'),
  {selected:true,disabled:true,onClick:'@mounted.toggle:9223372036854775807'});
eq(settings.toggle({...view(false),display:true,editing:true}, 'toggle').disabled,true);
bad(() => settings.toggle(view(1), 'toggle'));
bad(() => settings.toggle(view(false), 'a.b'));
const input = { props:{setting:view(true),unrelated:10} };
const result = renderTracked(ctx=>settings.toggle(ctx.props.setting,'toggle'), input);
eq(result.tree.selected,true);
eq(result.dependencies.filter(d=>d[1].join('.')==='props.unrelated'),[]);
eq(result.dependencies.filter(d=>d[0]==='keys'),[]);
eq(result.dependencies.some(d=>d[1].join('.')==='props.setting.revision'),true);
const skipped=renderTracked(ctx=>ctx.props.enabled?settings.toggle(ctx.props.setting,'toggle'):null,
  {props:{enabled:false,setting:view(true)}});
eq(skipped.tree,null); eq(skipped.dependencies,[['value',['props','enabled']]]);
// Exercise the actual authoring module and the v8 native wire tuple shapes.
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const {settingControl} = await import(new URL('setting-control.js', api));
const id = 9007199254740993n;
const callback = (value, extra = {}) => ({writable:true, editing:false, committed:value, display:value,
  bindingId:id, sequence:id+1n, revision:id+2n, editId:0,
  event:{type:'activate',action:'@mounted.1.settingEdit'}, ...extra});
const active = value => callback(value,{editing:true,editId:id,
  event:{type:'dragUpdate',button:0,action:'@mounted.1.settingEdit'}});
const color = Object.freeze({argb:-2147483648,rainbow:true,supportsAlpha:true});
const paint = {argb:-1,rainbow:false};
eq(settingControl.applyComposite(callback(color),'color',paint),['apply',id,id+1n,id+2n,'color',[-1,false]]);
eq(settingControl.previewComposite(active(color),'color',paint),['preview',id,id+1n,id,'color',[-1,false]]);
eq(settingControl.previewComposite(active(color),'color',null),['preview',id,id+1n,id,'color',null]);
for (const invalid of [{argb:2147483648,rainbow:false},{argb:0.1,rainbow:false},
  {argb:0,rainbow:0},{argb:NaN,rainbow:true},0,null]) {
  eq(settingControl.applyComposite(callback(color),'color',invalid),null);
  eq(settingControl.previewComposite(active(color),'color',invalid),['preview',id,id+1n,id,'color',null]);
}
eq(settingControl.applyComposite(callback({...color,supportsAlpha:undefined}),'color',paint),null);
eq(settingControl.applyComposite(callback(color,{display:{...color,supportsAlpha:false}}),'color',paint),null);
eq(settingControl.applyComposite(callback(color,{event:{type:'dragUpdate',button:0,action:'@mounted.settingEdit'}}),'color',paint),null);
eq(settingControl.applyComposite(callback(color,{writable:false}),'color',paint),null);
eq(settingControl.previewComposite(active(color),'unknown',paint),null);
const list = Object.freeze(['minecraft:stone','😀','\u00a0']);
const order = ['😀','minecraft:stone','\u00a0'];
const command = settingControl.applyComposite(callback(list),'string-list',order);
eq(command,['apply',id,id+1n,id+2n,'string-list',order]);
order.reverse();
eq(command[5],['😀','minecraft:stone','\u00a0']);
eq(settingControl.applyComposite(callback(list),'string-list',[]),['apply',id,id+1n,id+2n,'string-list',[]]);
const max = Array.from({length:256},(_,i)=>String(i).padEnd(256,'x'));
eq(settingControl.previewComposite(active(list),'string-list',max),['preview',id,id+1n,id,'string-list',max]);
for (const invalid of [['a','a'],[''],['\u001c'],['\u2000'],['x'.repeat(257)],Array(1),
  Array.from({length:257},(_,i)=>String(i)),[1],{},null]) {
  eq(settingControl.applyComposite(callback(list),'string-list',invalid),null);
  eq(settingControl.previewComposite(active(list),'string-list',invalid),['preview',id,id+1n,id,'string-list',null]);
}
eq(settingControl.applyComposite(callback(list),'color',paint),null);
eq(settingControl.previewComposite(active(color),'string-list',list),null);
eq(settingControl.beginEdit(callback(list,{event:{type:'dragBegin',button:0,action:'@mounted.settingEdit'}})),
  ['begin',id,id+1n,id+2n]);
eq(settingControl.commitEdit({...active(list),event:{type:'dragEnd',button:0,action:'@mounted.settingEdit'}}),
  ['commit',id,id+1n,id]);
// Native v8 composite shapes: read-only metadata stays outside complete replacement tuples.
const colorEntries = [{id:'a',override:null},{id:'b',override:{argb:-1,rainbow:true}}];
const colorList = {entries:colorEntries,fallback:{argb:-2,rainbow:false},supportsAlpha:true,
  listRevision:id,fallbackRevision:id+1n};
const overrides = [{id:'b',override:{argb:-3,rainbow:true}},{id:'a',override:null}];
const colorListCmd = settingControl.applyComposite(callback(colorList),'color-list',overrides);
eq(colorListCmd,['apply',id,id+1n,id+2n,'color-list',[['b',[-3,true]],['a',null]]]);
overrides[0].override.argb = 0;
overrides.reverse();
eq(colorListCmd[5],[['b',[-3,true]],['a',null]]);
eq(settingControl.applyComposite(callback(colorList),'color-list',[])[5],[]);
for (const invalid of [[{id:'a'}],[{id:'a',override:0}],[{id:'a',override:null},{id:'a',override:null}],
  [{id:'\u001c',override:null}],Array(1),colorList]) {
  eq(settingControl.applyComposite(callback(colorList),'color-list',invalid),null);
  eq(settingControl.previewComposite(active(colorList),'color-list',invalid),['preview',id,id+1n,id,'color-list',null]);
}
eq(settingControl.applyComposite(callback({...colorList,fallbackRevision:2**53}),'color-list',[]),null);

const rule = {id:'minecraft:stone',enabled:true,seconds:3600,uses:64,windowSeconds:0,
  scope:'pvp_grace',trigger:'totem_pop',blockMode:'any'};
const rules = [rule,{...rule,id:'minecraft:dirt',seconds:0,scope:'always',trigger:'consume_finish',blockMode:'none'}];
const ruleCmd = settingControl.applyComposite(callback(rules),'cooldown-rules',rules.slice().reverse());
eq(ruleCmd[5],[['minecraft:dirt',true,0,64,0,'always','consume_finish','none'],
  ['minecraft:stone',true,3600,64,0,'pvp_grace','totem_pop','any']]);
eq(settingControl.previewComposite(active(rules),'cooldown-rules',[])[5],[]);
for (const badRule of [{seconds:3601},{seconds:1.5},{uses:0},{uses:65},{windowSeconds:-1},
  {scope:'ALWAYS'},{trigger:'other'},{blockMode:null},{enabled:1}]) {
  const invalid = [{...rule,...badRule}];
  eq(settingControl.applyComposite(callback(rules),'cooldown-rules',invalid),null);
  eq(settingControl.previewComposite(active(rules),'cooldown-rules',invalid)[5],null);
}
eq(settingControl.applyComposite(callback(rules),'cooldown-rules',[rule,rule]),null);

const stops = [{id:'start',position:0,argb:-1,rainbow:false},
  {id:'mid',position:0.5,argb:-2,rainbow:true},{id:'end',position:1,argb:-3,rainbow:false}];
const gradient = {enabled:true,angleDegrees:90,stops,maxStops:3,supportsAlpha:true,supportsRainbow:true};
const gradCmd = settingControl.previewComposite(active(gradient),'gradient',{enabled:false,angleDegrees:360,stops});
eq(gradCmd,['preview',id,id+1n,id,'gradient',[false,360,[['start',0,-1,false],['mid',0.5,-2,true],['end',1,-3,false]]]]);
const hardEdge = {...gradient,stops:[stops[0],{...stops[1],position:0},stops[2]]};
eq(settingControl.applyComposite(callback(gradient),'gradient',hardEdge)[5][2][1][1],0);
for (const invalid of [{...gradient,angleDegrees:NaN},{...gradient,angleDegrees:361},
  {...gradient,stops:stops.slice(1)},{...gradient,stops:[stops[0],{...stops[1],id:'start'},stops[2]]},
  {...gradient,stops:[stops[0],{...stops[1],position:-0.1},stops[2]]},
  {...gradient,stops:[stops[0],{...stops[1],id:'x'.repeat(65)},stops[2]]},
  {...gradient,stops:[stops[0],stops[1],{...stops[1],id:'extra'},stops[2]]}]) {
  eq(settingControl.applyComposite(callback(gradient),'gradient',invalid),null);
  eq(settingControl.previewComposite(active(gradient),'gradient',invalid)[5],null);
}
const restricted = {...gradient,supportsAlpha:false,supportsRainbow:false,
  stops:stops.map(s=>({...s,rainbow:false}))};
eq(settingControl.applyComposite(callback(restricted),'gradient',gradient),null);
eq(settingControl.applyComposite(callback(restricted),'gradient',{...restricted,
  stops:[{...stops[0],argb:0},restricted.stops[1],stops[2]]}),null);
eq(settingControl.previewComposite(active(gradient),'gradient',null)[5],null);
eq(settingControl.applyComposite(callback(gradient,{display:{...gradient,maxStops:4}}),'gradient',gradient),null);
stops[1].argb = 0;
eq(gradCmd[5][2][1],[ 'mid',0.5,-2,true ]);
console.log(`setting views: ${count} assertions`);
