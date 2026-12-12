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
eq(read.count({ get count() { accesses++; return 3n; } }), 3n);
eq(accesses, 1);
const special = mounted.define({ ['__proto__']: 'theme', constructor: 'boolean', '': 'double', '界😀': 'long' });
const exact = { ['__proto__']: '', constructor: false, '': 1, '界😀': 42 };
for (const name of Object.keys(exact)) eq(special[name](exact), exact[name]);
for (const value of [null, undefined, [], 'x', 1, new Date(), Object.create({ count: 'long' }),
  { count: 'constructor' }, { count: 'toString' }, { count: 'float' }, { count: null }, { count: {} },
  { [Symbol('field')]: 'long' }, Object.defineProperty({}, 'hidden', { value: 'long' })]) reject(() => mounted.define(value));
reject(() => mounted.define({}), RangeError);
const max = Object.fromEntries(Array.from({ length: 128 }, (_, i) => [`f${i}`, 'long']));
eq(Object.keys(mounted.define(max)).length, 128);
reject(() => mounted.define({ ...max, overflow: 'boolean' }), RangeError);
let definitions = 0;
const compiled = mounted.define({ get count() { definitions++; return 'long'; } });
eq(compiled.count(props), props.count);
eq(compiled.count({ count: 3 }), 3);
eq(definitions, 1);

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
console.log(`Mounted state authoring assertions: ${assertions}`);
