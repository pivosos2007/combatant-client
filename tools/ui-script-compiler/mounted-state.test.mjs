/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

async function library(name) {
  const source = await readFile(new URL(`../../src/main/resources/assets/combatant/ui/api/${name}`, import.meta.url), 'utf8');
  return import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'));
}
const { mounted } = await library('mounted.js');
const { renderTracked } = await library('dependency_tracking.js');
let assertions = 0;
function eq(actual, expected) { assert.deepEqual(actual, expected); assertions++; }
function reject(fn, error = TypeError) { assert.throws(fn, error); assertions++; }

const fields = { count: 'long', amount: 'double', enabled: 'boolean', palette: 'theme',
  language: 'locale', density: 'density', font: 'typography', motion: 'reducedMotion', preview: 'preview' };
const read = mounted.define(fields);
eq(Object.isFrozen(mounted), true);
eq(Object.isFrozen(read), true);
eq(Object.getPrototypeOf(read), null);
const props = Object.freeze({ count: 9007199254740993n, amount: -0, enabled: true, palette: '',
  language: 'fr-CA', density: 'compact', font: 'body', motion: true, preview: false });
for (const name of Object.keys(fields)) eq(read[name](props), props[name]);
fields.count = 'boolean';
eq(read.count(props), props.count);
for (const count of [0, -0, 1, -1, Number.MAX_SAFE_INTEGER, Number.MIN_SAFE_INTEGER, 0n,
  -(1n << 63n), (1n << 63n) - 1n]) eq(read.count({ count }), count);
for (const count of [NaN, Infinity, -Infinity, 0.1, 2 ** 53, -(2 ** 53), 1n << 63n,
  -(1n << 63n) - 1n, null, undefined, true, '42', {}, new Number(1)]) reject(() => read.count({ count }));
for (const amount of [NaN, Infinity, -Infinity, -0, Number.MIN_VALUE, Number.MAX_VALUE]) eq(read.amount({ amount }), amount);
for (const amount of [1n, null, undefined, '2', true]) reject(() => read.amount({ amount }));
for (const name of ['enabled', 'motion', 'preview']) {
  eq(read[name]({ [name]: true }), true);
  eq(read[name]({ [name]: false }), false);
  for (const value of [0, 1, 'true', null, undefined]) reject(() => read[name]({ [name]: value }));
}
for (const name of ['palette', 'language', 'density', 'font']) {
  eq(read[name]({ [name]: '' }), '');
  eq(read[name]({ [name]: '😀' }), '😀');
  for (const value of [1, false, null, undefined, new String('x')]) reject(() => read[name]({ [name]: value }));
}
reject(() => read.count({}));
reject(() => read.count(Object.create({ count: 1 })));
for (const input of [null, undefined, [], 1, 'snapshot', () => 1]) reject(() => read.count(input));
let accesses = 0;
const accessor = { get count() { accesses++; return 3n; } };
reject(() => read.count(accessor));
reject(() => read.count(Object.create(accessor)));
reject(() => read.count(Object.defineProperty({}, 'count', { value: 3n })));
eq(accesses, 0);
const inconsistent = new Proxy({ count: 3n }, {
  get(target, key, receiver) { return key === 'count' ? 4n : Reflect.get(target, key, receiver); }
});
reject(() => read.count(inconsistent));
const negativeZero = new Proxy({ amount: -0 }, {
  get(target, key, receiver) { return key === 'amount' ? 0 : Reflect.get(target, key, receiver); }
});
reject(() => read.amount(negativeZero));

// Host source lookup and primitive readers share the same data-field boundary.
// Missing ordinary names still produce value dependencies; inherited names use
// presence observations without invoking their getters.
const projection = mounted.project({ name: 'state' }, { count: 'long' });
const projectedCount = projection.select(['count'], count => count);
const inheritedSource = Object.create({ get state() { accesses++; return { count: 99 }; } });
eq(projectedCount(inheritedSource), undefined);
reject(() => projectedCount({ get state() { accesses++; return { count: 99 }; } }));
reject(() => projectedCount(Object.defineProperty({}, 'state', { value: { count: 99 } })));
eq(accesses, 0);
const absentSource = renderTracked(ctx => projectedCount(ctx.props) ?? 'missing', { props: {} });
eq(absentSource.tree, 'missing');
eq(absentSource.dependencies, [['value', ['props', 'state']]]);
const inheritedRead = renderTracked(ctx => projectedCount(ctx.props) ?? 'missing', { props: inheritedSource });
eq(inheritedRead.tree, 'missing');
eq(inheritedRead.dependencies, [['has', ['props', 'state']]]);
const presentRead = renderTracked(ctx => projectedCount(ctx.props), { props: { state: { count: 3n } } });
eq(presentRead.tree, 3n);
eq(presentRead.dependencies, [['value', ['props', 'state']], ['value', ['props', 'state', 'count']]]);
const constructorProjection = mounted.project({ name: 'constructor' }, { count: 'long' });
const constructorRead = constructorProjection.select(['count'], count => count);
const absentConstructor = renderTracked(ctx => constructorRead(ctx.props) ?? 'missing', { props: {} });
eq(absentConstructor.tree, 'missing');
eq(absentConstructor.dependencies, [['has', ['props', 'constructor']]]);
eq(constructorRead({ constructor: { count: 4 } }), 4);
const missingCount = renderTracked(ctx => {
  try { return read.count(ctx.props); } catch (error) { return error instanceof TypeError ? 'missing' : 'wrong'; }
}, { props: Object.create(accessor) });
eq(missingCount.tree, 'missing');
eq(missingCount.dependencies, [['has', ['props', 'count']]]);
eq(accesses, 0);
const special = mounted.define({ ['__proto__']: 'theme', constructor: 'boolean', '': 'double', '界😀': 'long' });
const exact = { ['__proto__']: '', constructor: false, '': 1, '界😀': 42 };
for (const name of Object.keys(exact)) eq(special[name](exact), exact[name]);
for (const value of [null, undefined, [], 'x', 1, new Date(), Object.create({ count: 'long' }),
  { count: 'constructor' }, { count: 'toString' }, { count: null }, { count: {} },
  { [Symbol('field')]: 'long' }, Object.defineProperty({}, 'hidden', { value: 'long' })]) reject(() => mounted.define(value));
reject(() => mounted.define({}), RangeError);
const max = Object.fromEntries(Array.from({ length: 128 }, (_, i) => [`f${i}`, 'long']));
eq(Object.keys(mounted.define(max)).length, 128);
reject(() => mounted.define({ ...max, overflow: 'boolean' }), RangeError);
let definitions = 0;
reject(() => mounted.define({ get count() { definitions++; return 'long'; } }));
eq(definitions, 0);
const compiled = mounted.define({ count: 'long' });
eq(compiled.count(props), props.count);
eq(compiled.count({ count: 3 }), 3);

// Exercise the real tracker, with an independent unused-field trap and two snapshots.
const render = ctx => ({ text: `${read.enabled(ctx.props) ? read.count(ctx.props) : 'off'}:${read.language(ctx.props)}` });
const a = renderTracked(render, { props: { ...props, get amount() { throw new Error('unused field read'); } } });
eq(a.tree, { text: '9007199254740993:fr-CA' });
eq(a.dependencies, [['value', ['props', 'enabled']], ['value', ['props', 'count']], ['value', ['props', 'language']]]);
const b = renderTracked(render, { props: { ...props, enabled: false, language: 'en', get count() { throw new Error('inactive branch read'); } } });
eq(b.tree, { text: 'off:en' });
eq(b.dependencies, [['value', ['props', 'enabled']], ['value', ['props', 'language']]]);
// Reusing the module declaration across independent render contexts retains no previous value.
const c = renderTracked(render, { props: { ...props, count: 12, language: 'de' } });
eq(c.tree, { text: '12:de' });
eq(c.dependencies, a.dependencies);
// A current snapshot object has stable identity at the same tracked path, while
// distinct paths must continue to record their independent dependency addresses.
const shared = { count: 9007199254740993n, get ignored() { throw new Error('unread nested field'); } };
const nested = { props: { left: shared, right: shared, rows: [{ count: 4 }] } };
const identities = renderTracked(ctx => {
  const left = ctx.props.left;
  const right = ctx.props.right;
  eq(ctx.props === ctx.props, true);
  eq(left === ctx.props.left, true);
  eq(right === ctx.props.right, true);
  eq(left === right, false);
  eq(ctx.props.rows[0] === ctx.props.rows[0], true);
  return { left: read.count(left), right: read.count(right), row: read.count(ctx.props.rows[0]) };
}, nested);
eq(identities.tree, { left: shared.count, right: shared.count, row: 4 });
eq(identities.dependencies, [
  ['value', ['props', 'left']], ['value', ['props', 'right']],
  ['value', ['props', 'rows']], ['value', ['props', 'rows', '0']],
  ['value', ['props', 'left', 'count']], ['value', ['props', 'right', 'count']],
  ['value', ['props', 'rows', '0', 'count']],
]);
// Object reads still observe accessors; a replacement cannot return the cached
// previous object. The cache is invocation-local even for a reused input object.
let calls = 0;
const replaced = renderTracked(ctx => {
  const first = ctx.props.state;
  const second = ctx.props.state;
  eq(first === second, false);
  return [read.count(first), read.count(second)];
}, { props: { get state() { return { count: ++calls }; } } });
eq(replaced.tree, [1, 2]); eq(calls, 2);
eq(replaced.dependencies, [['value', ['props', 'state']], ['value', ['props', 'state', 'count']]]);
let previousProxy;
for (let i = 0; i < 2; i++) {
  const current = renderTracked(ctx => {
    const state = ctx.props.left;
    eq(state === previousProxy, false);
    previousProxy = state;
    return read.count(state);
  }, nested);
  eq(current.tree, shared.count);
  eq(current.dependencies, [['value', ['props', 'left']], ['value', ['props', 'left', 'count']]]);
}
previousProxy = undefined;

// Escaped records retain every literal key, including __proto__ as data, and
// neither the result nor its nested values contain live tracking proxies.
const record = { ['__proto__']: { marker: 'data' }, constructor: false, '': -0, '界😀': 42n };
const detached = renderTracked(ctx => ({ view: ctx.props.state, alias: ctx.props.state }), { props: { state: record } });
eq(detached.tree.view, record);
eq(Object.getPrototypeOf(detached.tree.view), Object.prototype);
eq(Object.hasOwn(detached.tree.view, '__proto__'), true);
eq(detached.tree.view.__proto__, { marker: 'data' });
eq(detached.tree.view === detached.tree.alias, true);
eq(detached.tree.view === record, false);
eq(Object.keys(detached.tree.view), Object.keys(record));
eq(detached.dependencies, [['value', ['props', 'state']]]);
const specialEscaped = renderTracked(ctx => ({ ['__proto__']: ctx.props.state, child: ctx.props.child }),
  { props: { state: 'literal', child: { count: 3 } } });
eq(Object.hasOwn(specialEscaped.tree, '__proto__'), true);
eq(specialEscaped.tree.__proto__, 'literal');
eq(Object.getPrototypeOf(specialEscaped.tree), Object.prototype);
eq(specialEscaped.tree.child, { count: 3 });
eq(specialEscaped.dependencies, [['value', ['props', 'state']], ['value', ['props', 'child']]]);
const whole = renderTracked(ctx => ({ selected: read.count(ctx.props), snapshot: ctx.props }),
  { props: { count: 5, ['__proto__']: 'literal', '': true } });
eq(whole.tree.snapshot, { count: 5, ['__proto__']: 'literal', '': true });
eq(whole.dependencies, [['value', ['props']], ['value', ['props', 'count']]]);

// The dependency limit changes the native invalidation policy, not object identity.
const oversized = { props: Object.fromEntries(Array.from({ length: 2050 }, (_, i) => [`f${i}`, { count: i }])) };
const overflowed = renderTracked(ctx => {
  for (let i = 0; i < 2050; i++) eq(read.count(ctx.props[`f${i}`]), i);
  eq(ctx.props.f2049 === ctx.props.f2049, true);
  return { count: read.count(ctx.props.f2049) };
}, oversized);
eq(overflowed.dependencies, null);
eq(overflowed.tree, { count: 2049 });
console.log(`Mounted state authoring assertions: ${assertions}`);
