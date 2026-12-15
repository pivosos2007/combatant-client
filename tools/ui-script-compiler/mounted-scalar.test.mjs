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
const { mounted } = await import(new URL('mounted.js', api));
const { collection } = await import(new URL('collection.js', api));

const s = mounted.scalar;
const fields = s.sources({width: {field: 7, unit: 'px'}, opacity: {field: 2, unit: 'scalar'}});
const twice = s.multiply(fields.width, s.literal(2));
const result = s.bind('intrinsicWidth', s.add(twice, twice));
assert.deepEqual(result.nativeScalar, {
  destination: 'intrinsicWidth', inputs: [[7, 'px']], instructions: [
    [0, 0, -1, -1, 0, 'scalar'], [1, -1, -1, -1, 2, 'scalar'],
    [6, 0, 1, -1, 0, 'scalar'], [4, 2, 2, -1, 0, 'scalar'],
  ],
});
assert.deepEqual(s.bind('intrinsicWidth', s.add(twice, twice)), result);
assert.ok(Object.isFrozen(result) && Object.isFrozen(result.nativeScalar));
assert.ok(Object.isFrozen(result.nativeScalar.inputs) && Object.isFrozen(result.nativeScalar.inputs[0]));
assert.ok(Object.isFrozen(result.nativeScalar.instructions) && Object.isFrozen(result.nativeScalar.instructions[0]));
assert.ok(Object.isFrozen(fields) && Object.isFrozen(fields.width));
assert.deepEqual(s.bind('runtimeOpacity', s.literal(.25)).nativeScalar.instructions,
  [[1, -1, -1, -1, .25, 'scalar']]);
assert.deepEqual(s.bind('runtimeOpacity', s.divide(fields.width, fields.width)).nativeScalar.instructions,
  [[0, 0, -1, -1, 0, 'scalar'], [7, 0, 0, -1, 0, 'scalar']]);
const zero = s.literal(0, 'px'), one = s.literal(1, 'px');
assert.equal(s.bind('runtimeOpacity', s.smoothstep(zero, one, fields.width)).nativeScalar.instructions.at(-1)[0], 12);
assert.equal(s.bind('intrinsicWidth', s.lerp(zero, one, fields.opacity)).nativeScalar.instructions.at(-1)[0], 11);
assert.equal(s.bind('intrinsicWidth', s.clamp(fields.width, zero, one)).nativeScalar.instructions.at(-1)[0], 10);
assert.equal(s.bind('intrinsicWidth', s.negate(fields.width)).nativeScalar.instructions.at(-1)[0], 2);
assert.equal(s.bind('intrinsicWidth', s.abs(fields.width)).nativeScalar.instructions.at(-1)[0], 3);
assert.equal(s.bind('intrinsicWidth', s.subtract(fields.width, zero)).nativeScalar.instructions.at(-1)[0], 5);
assert.equal(s.bind('intrinsicWidth', s.min(fields.width, one)).nativeScalar.instructions.at(-1)[0], 8);
assert.equal(s.bind('intrinsicWidth', s.max(fields.width, zero)).nativeScalar.instructions.at(-1)[0], 9);
for (const invalid of [NaN, Infinity, '2', 2n, true]) assert.throws(() => s.literal(invalid), TypeError);
for (const invalid of [-1, 128, 1.5, '2', true]) {
  assert.throws(() => s.sources({bad: {field: invalid, unit: 'scalar'}}), TypeError);
}
assert.throws(() => s.sources({a: {field: 0, unit: 'px'}, b: {field: 0, unit: 'px'}}), TypeError);
assert.throws(() => s.sources({a: {field: 0, unit: 'ms'}}), TypeError);
assert.throws(() => s.sources({a: {field: 0, unit: 'px', capability: true}}), TypeError);
assert.throws(() => s.sources([]), TypeError);
assert.throws(() => s.add(fields.width, fields.opacity), TypeError);
assert.throws(() => s.multiply(fields.width, fields.width), TypeError);
assert.throws(() => s.divide(fields.opacity, fields.width), TypeError);
assert.throws(() => s.lerp(zero, one, fields.width), TypeError);
assert.throws(() => s.bind('runtimeOpacity', fields.width), TypeError);
assert.throws(() => s.bind('unknown', fields.opacity), TypeError);
assert.throws(() => s.bind('runtimeOpacity', {unit: 'scalar'}), TypeError);
const alias = s.sources({also: {field: 7, unit: 'scalar'}}).also;
assert.throws(() => s.bind('intrinsicWidth', s.multiply(fields.width, alias)), TypeError);
const many = s.sources(Object.fromEntries(Array.from({length: 33}, (_, field) => [`f${field}`, {field, unit: 'scalar'}])));
const values = Object.values(many);
assert.equal(s.bind('runtimeOpacity', values.slice(0, 32).reduce(s.add)).nativeScalar.inputs.length, 32);
assert.throws(() => s.bind('runtimeOpacity', values.reduce(s.add)), TypeError);
let deep = fields.opacity;
for (let i = 0; i < 255; i++) deep = s.negate(deep);
assert.equal(s.bind('runtimeOpacity', deep).nativeScalar.instructions.length, 256);
assert.throws(() => s.bind('runtimeOpacity', s.negate(deep)), TypeError);
const readers = mounted.define({a: 'long', b: 'double'});
assert.equal(readers.a({a: 9007199254740993n}), 9007199254740993n);
assert.equal(readers.b({b: Infinity}), Infinity);
console.log('mounted scalar authoring contract');

// Acknowledged source presence must be observed without enumerating its fields.
const left = mounted.project({name: 'left'}, {opacity: 'double', revision: 'long'});
const row = mounted.project({prefix: 'detail:'}, {opacity: 'double'});
const accessed = [];
const valuesByName = Object.create(null);
const tracked = new Proxy(valuesByName, {get(target, key) { accessed.push(key); return target[key]; }});
assert.equal(left.read(tracked), null);
assert.deepEqual(accessed, ['left']);
const snapshot = Object.freeze({opacity: .3, revision: 9007199254740993n});
valuesByName.left = snapshot;
assert.equal(left.read(tracked), snapshot);
assert.equal(left.readers.revision(left.read(tracked)), 9007199254740993n);
const rowKey = collection.virtualKey('list', 9007199254740993n);
assert.equal(rowKey, '@collection:virtual:4:list:b:9007199254740993');
assert.equal(row.read(tracked, rowKey), null);
valuesByName['detail:' + rowKey] = snapshot;
assert.equal(row.read(tracked, rowKey), snapshot);
assert.equal(row.read(tracked, collection.virtualKey('list', 9007199254740994n)), null);
assert.equal(row.read(tracked, collection.virtualKey('list', '9007199254740993')), null);
const secondRule = mounted.project({prefix:'other:'}, {opacity:'double'});
assert.equal(secondRule.read(tracked, rowKey), null);
valuesByName['other:' + rowKey] = {opacity:.8};
assert.equal(secondRule.readers.opacity(secondRule.read(tracked, rowKey)), .8);
assert.equal(row.readers.opacity(row.read(tracked, rowKey)), .3);
delete valuesByName.left;
assert.equal(left.read(tracked), null);
assert.equal(left.read(Object.create({left: snapshot})), null);
for (const invalid of [null, undefined, [], 1, new Date()]) {
  assert.throws(() => left.read({left: invalid}), TypeError);
}
assert.throws(() => left.readers.opacity(left.read({left: {opacity: 'wrong'}})), TypeError);
for (const address of [{}, {name:'a',prefix:'b'}, {name:''}, {name:'\u001c'}, {name:'a'.repeat(257)},
  {get name(){throw new Error('address getter must not run');}}]) {
  assert.throws(() => mounted.project(address, {opacity:'double'}), TypeError);
}
assert.throws(() => row.read(tracked, 'x'.repeat(256)), TypeError);
assert.ok(Object.isFrozen(left) && Object.isFrozen(left.readers));

const fadeBinding = {id:'fade', destination:'runtimeOpacity', expression:fields.opacity};
const sizeBinding = {id:'size', destination:'intrinsicWidth', expression:fields.width};
const heightBinding = {id:'height', destination:'intrinsicHeight', expression:fields.width};
const authoredSet = s.bindAll([fadeBinding, sizeBinding, heightBinding]);
assert.deepEqual(authoredSet, {nativeScalars: [fadeBinding, sizeBinding, heightBinding].map(b => ({
  id:b.id, declaration:s.bind(b.destination,b.expression).nativeScalar,
}))});
assert.ok(Object.isFrozen(authoredSet) && Object.isFrozen(authoredSet.nativeScalars));
for (const entry of authoredSet.nativeScalars) {
  assert.ok(Object.isFrozen(entry) && Object.isFrozen(entry.declaration));
  assert.ok(Object.isFrozen(entry.declaration.inputs) && Object.isFrozen(entry.declaration.instructions));
  assert.ok(entry.declaration.inputs.every(Object.isFrozen) && entry.declaration.instructions.every(Object.isFrozen));
}
assert.deepEqual(s.bindAll([heightBinding,sizeBinding,fadeBinding]).nativeScalars, [...authoredSet.nativeScalars].reverse());
assert.deepEqual(s.bindAll([{...fadeBinding,id:'nativeScalar'}]).nativeScalars[0].declaration,
  s.bind('runtimeOpacity',fields.opacity).nativeScalar);
assert.equal(s.bindAll([{...fadeBinding,id:'x'.repeat(128)}]).nativeScalars[0].id.length,128);
assert.equal(s.bindAll([{...fadeBinding,id:'\u00a0'}]).nativeScalars[0].id,'\u00a0');
for (const invalid of [[], new Array(1), [fadeBinding, sizeBinding, heightBinding, fadeBinding],
  [fadeBinding,{...sizeBinding,id:'fade'}], [fadeBinding,{...fadeBinding,id:'other'}],
  [{...fadeBinding,id:''}], [{...fadeBinding,id:'\u001c'}], [{...fadeBinding,id:'x'.repeat(129)}],
  [{...fadeBinding,expression:fields.width}], [{...fadeBinding,expression:{unit:'scalar'}}],
  [{...fadeBinding,destination:'unknown'}], [{...fadeBinding,handle:1}],
  [{...fadeBinding,get id(){throw new Error('getter must not run');}}],
  Object.defineProperty([fadeBinding], '0', {get(){throw new Error('getter must not run');}})]) {
  assert.throws(() => s.bindAll(invalid), TypeError);
}

let builds = 0;
const panelProgram = mounted.program({name:'panel'}, {
  width:{field:7,unit:'px'}, opacity:{field:2,unit:'scalar'}, revision:'long',
}, refs => {
  builds++;
  assert.deepEqual(Object.keys(refs), ['width','opacity']);
  return {
    fade:{destination:'runtimeOpacity',expression:refs.opacity,fallback:1},
    size:{destination:'intrinsicWidth',expression:s.multiply(refs.width,s.literal(2)),fallback:30},
  };
});
const panelProps = {width:15,opacity:.2,revision:9007199254740993n};
const boot = panelProgram.attributes({});
const active = panelProgram.attributes({panel:panelProps});
assert.deepEqual(boot,{props:{runtimeOpacity:1,intrinsicWidth:30},meta:{}});
assert.equal(active.props,boot.props);
assert.deepEqual(active.meta.nativeScalars.map(({id,declaration}) => [id,declaration.inputs]),
  [['fade',[[2,'scalar']]],['size',[[7,'px']]]]);
assert.equal(panelProgram.attributes({panel:{...panelProps,opacity:.3}}),active);
assert.equal(panelProgram.attributes({}),boot);
assert.equal(panelProgram.readers.revision(panelProgram.read({panel:panelProps})),9007199254740993n);
assert.equal(builds,1);
assert.ok(Object.isFrozen(active) && Object.isFrozen(boot) && Object.isFrozen(active.props));
assert.throws(() => panelProgram.attributes({panel:null}),TypeError);
const observed = [];
const propsOnly = new Proxy({panel:panelProps},{get(target,key){observed.push(key);return target[key];}});
assert.equal(panelProgram.attributes(propsOnly),active);
assert.deepEqual(observed,['panel']);
const rowProgram = mounted.program({prefix:'detail:'},{width:{field:7,unit:'px'}}, ({width}) => ({
  size:{destination:'intrinsicWidth',expression:width,fallback:10},
}));
assert.equal(rowProgram.attributes(valuesByName,rowKey).meta.nativeScalars[0].id,'size');
assert.deepEqual(rowProgram.attributes(valuesByName,collection.virtualKey('list','9007199254740993')).meta,{});
assert.throws(() => rowProgram.attributes(valuesByName),TypeError);
const programFields = {opacity:{field:2,unit:'scalar'}};
const fixedAddress = {name:'panel'};
const withFade = expression => ({fade:{destination:'runtimeOpacity',expression,fallback:1}});
assert.throws(() => mounted.program(fixedAddress,programFields,() => withFade(fields.opacity)),TypeError);
assert.throws(() => mounted.program(fixedAddress,programFields,({opacity}) => withFade(s.add(opacity,fields.opacity))),TypeError);
assert.doesNotThrow(() => mounted.program(fixedAddress,{revision:'long'},() => withFade(s.literal(.5))));
for (const fallback of [Infinity, NaN, 1e39, '1', 1n]) {
  assert.throws(() => mounted.program(fixedAddress,programFields,({opacity}) => ({fade:{
    destination:'runtimeOpacity',expression:opacity,fallback,
  }})),TypeError);
}
assert.throws(() => mounted.program(fixedAddress,programFields,({opacity}) => ({...withFade(opacity),
  duplicate:{destination:'runtimeOpacity',expression:opacity,fallback:0},
})),TypeError);
assert.throws(() => mounted.program(fixedAddress,{get opacity(){throw new Error('schema getter');}},() => ({})),TypeError);
assert.throws(() => mounted.program(fixedAddress,programFields,() => ({get fade(){throw new Error('binding getter');}})),TypeError);
assert.throws(() => mounted.program(fixedAddress,programFields,() => ({})),TypeError);

const child = {type:'text',key:'label'};
const style = {width:80};
const events = {click:'open'};
const init = {key:'panel',style,events,children:[child],title:'Label',
  props:{custom:42,intrinsicHeight:12},meta:{trace:'panel'}};
const composedBoot = panelProgram.apply({},init);
const composedActive = panelProgram.apply({panel:panelProps},init);
assert.deepEqual(composedBoot.props,{custom:42,intrinsicHeight:12,runtimeOpacity:1,intrinsicWidth:30});
assert.deepEqual(composedBoot.meta,{trace:'panel'});
assert.deepEqual(composedActive.meta,{trace:'panel',...active.meta});
assert.deepEqual(composedActive.props,composedBoot.props);
for (const composed of [composedBoot,composedActive]) {
  assert.equal(composed.key,'panel');
  assert.equal(composed.title,'Label');
  assert.equal(composed.style,style);
  assert.equal(composed.events,events);
  assert.equal(composed.children,init.children);
  assert.ok(Object.isFrozen(composed) && Object.isFrozen(composed.props) && Object.isFrozen(composed.meta));
}
assert.deepEqual(init.props,{custom:42,intrinsicHeight:12});
assert.deepEqual(init.meta,{trace:'panel'});
assert.equal(panelProgram.apply({},{}).props,boot.props);
const prepared = panelProgram.prepare(init);
const preparedBoot = prepared({});
const preparedActive = prepared({panel:panelProps});
assert.deepEqual(preparedBoot,composedBoot);
assert.deepEqual(preparedActive,composedActive);
assert.equal(preparedActive.props,preparedBoot.props);
assert.equal(prepared({panel:{...panelProps,opacity:.8}}),preparedActive);
assert.equal(prepared({}),preparedBoot);
observed.length = 0;
assert.equal(prepared(propsOnly),preparedActive);
assert.deepEqual(observed,['panel']);
observed.length = 0;
assert.deepEqual(panelProgram.apply(propsOnly,init),composedActive);
assert.deepEqual(observed,['panel']);
init.key = 'new'; init.props.custom = 99; init.meta.trace = 'new';
assert.equal(prepared({}).key,'panel');
assert.equal(prepared({}).props.custom,42);
assert.equal(prepared({}).meta.trace,'panel');
assert.equal(panelProgram.apply({},init).key,'new');
assert.equal(panelProgram.apply({},init).props.custom,99);
const preparedRow = rowProgram.prepare({key:'row',props:{label:'row'}});
assert.equal(preparedRow(valuesByName,rowKey).meta.nativeScalars[0].id,'size');
assert.deepEqual(preparedRow(valuesByName,collection.virtualKey('list','9007199254740993')).meta,{});
assert.throws(() => preparedRow(valuesByName),TypeError);
assert.equal(rowProgram.apply(valuesByName,{props:{label:'row'}},rowKey).props.label,'row');
for (const invalid of [null, [], {runtimeOpacity:undefined},{intrinsicWidth:30},
  {props:{runtimeOpacity:1}},{props:{intrinsicWidth:undefined}},
  {meta:{nativeScalar:undefined}},{meta:{nativeScalars:[]}},
  {props:[]},{meta:1}, {get props(){throw new Error('getter must not run');}},
  {props:{get label(){throw new Error('getter must not run');}}}]) {
  assert.throws(() => panelProgram.apply({},invalid),TypeError);
  assert.throws(() => panelProgram.apply({panel:panelProps},invalid),TypeError);
  assert.throws(() => panelProgram.prepare(invalid),TypeError);
}
assert.equal(builds,1);

// Schema values must agree with the actual emitted instructions and destination checks.
const scalarSchema = JSON.parse(readFileSync(new URL('./ui.schema.json', import.meta.url), 'utf8')).mountedScalar;
const opExpressions = {input:fields.opacity, constant:s.literal(.5), negate:s.negate(fields.opacity),
  abs:s.abs(fields.opacity), add:s.add(fields.opacity,s.literal(1)), subtract:s.subtract(fields.opacity,s.literal(1)),
  multiply:s.multiply(fields.opacity,s.literal(2)), divide:s.divide(fields.opacity,s.literal(2)),
  min:s.min(fields.opacity,s.literal(0)), max:s.max(fields.opacity,s.literal(1)),
  clamp:s.clamp(fields.opacity,s.literal(0),s.literal(1)), lerp:s.lerp(s.literal(0),s.literal(1),fields.opacity),
  smoothstep:s.smoothstep(s.literal(0),s.literal(1),fields.opacity)};
assert.deepEqual(Object.keys(opExpressions),Object.keys(scalarSchema.opcodes));
for (const [name, expr] of Object.entries(opExpressions)) {
  assert.equal(s.bind('runtimeOpacity',expr).nativeScalar.instructions.at(-1)[0],scalarSchema.opcodes[name]);
}
for (const [destination, unit] of Object.entries(scalarSchema.destinations)) {
  for (const candidate of scalarSchema.units) {
    if (candidate === unit) assert.equal(s.bind(destination,s.literal(1,candidate)).nativeScalar.destination,destination);
    else assert.throws(() => s.bind(destination,s.literal(1,candidate)),TypeError);
  }
}

// Cold selectors share the original host read path and never inspect unselected values.
const selectedProjection = mounted.project({name:'selection'}, {
  width:'double', revision:'long', enabled:'boolean', locale:'locale', extra:'double',
});
const dependencyNames = ['revision', 'width', 'enabled'];
let computations = 0;
const summary = selectedProjection.select(dependencyNames, (revision, width, enabled) => {
  computations++;
  return enabled ? `${revision}:${width}` : 'disabled';
});
dependencyNames[0] = 'extra'; // The cold declaration has already bound the original readers.
const sourceAccess = [], fieldAccess = [];
const selectionProps = Object.create(null);
const observedProps = new Proxy(selectionProps, {get(target,key) { sourceAccess.push(key); return target[key]; }});
assert.equal(summary(observedProps), undefined);
assert.deepEqual(sourceAccess, ['selection']);
assert.equal(computations, 0);
const selectionFields = {width:12.5, revision:9007199254740993n, enabled:true, locale:'ru', extra:'invalid'};
selectionProps.selection = new Proxy(selectionFields, {get(target,key) { fieldAccess.push(key); return target[key]; }});
assert.equal(summary(observedProps), '9007199254740993:12.5');
assert.deepEqual(fieldAccess, ['revision','width','enabled']);
assert.deepEqual(sourceAccess, ['selection','selection']);
assert.equal(computations, 1);
selectionFields.enabled = false;
assert.equal(summary(observedProps), 'disabled');
selectionFields.width = 'wrong';
assert.throws(() => summary(observedProps), TypeError);
assert.equal(computations, 2);
delete selectionProps.selection;
assert.equal(summary(observedProps), undefined);
assert.equal(computations, 2);
assert.throws(() => selectedProjection.select([], () => 0), TypeError);
assert.throws(() => selectedProjection.select(['unknown'], () => 0), TypeError);
assert.throws(() => selectedProjection.select(['width','width'], () => 0), TypeError);
assert.throws(() => selectedProjection.select(new Array(1), () => 0), TypeError);
assert.throws(() => selectedProjection.select(['width'], null), TypeError);
const accessorFields = Object.defineProperty([], 0, {enumerable:true, get() { throw new Error('must not run'); }});
assert.throws(() => selectedProjection.select(accessorFields, () => 0), TypeError);
const pair = selectedProjection.select(['width','enabled'], (width, enabled) => enabled ? width : 0);
assert.equal(pair({selection:{width:12.5,enabled:true}}),12.5);
const four = selectedProjection.select(['width','revision','enabled','locale'], (...args) => args);
assert.deepEqual(four({selection:{width:12.5,revision:1n,enabled:true,locale:'ru'}}),[12.5,1n,true,'ru']);
const large = selectedProjection.select(['width','revision','enabled','locale','extra'], (...args) => args);
assert.deepEqual(large({selection:{width:12.5,revision:1n,enabled:true,locale:'ru',extra:4}}), [12.5,1n,true,'ru',4]);
const rowSelector = row.select(['opacity'], value => value * 2);
const rowProps = {[`detail:${rowKey}`]:{opacity:.25}};
assert.equal(rowSelector(rowProps,rowKey), .5);
assert.equal(rowSelector(rowProps,collection.virtualKey('list','9007199254740993')), undefined);
assert.throws(() => rowSelector(rowProps), TypeError);
const computedProgram = mounted.program({name:'computed'}, {opacity:{field:0,unit:'scalar'},revision:'long'},
  ({opacity}) => ({fade:{destination:'runtimeOpacity',expression:opacity,fallback:1}}));
const selectRevision = computedProgram.select(['revision'], value => value);
assert.equal(selectRevision({computed:{revision:9007199254740993n}}), 9007199254740993n);
assert.equal(selectRevision({}), undefined);
