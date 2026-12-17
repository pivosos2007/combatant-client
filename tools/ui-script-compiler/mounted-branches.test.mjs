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

const projection = mounted.project({name: 'state'}, {enabled: 'boolean', detail: 'boolean',
  count: 'long', amount: 'double', label: 'theme'});
let gates = 0, yesCalls = 0, noCalls = 0, inactiveReads = 0;
const enabled = projection.select(['enabled'], value => { gates++; return value; });
const yes = projection.select(['count', 'amount'], (count, amount) => { yesCalls++; return `${count}:${amount}`; });
const no = projection.select(['label'], label => { noCalls++; return label; });
const choose = projection.branch(enabled, yes, no);
// An absent source (bootstrap/retirement) cannot run either branch or the condition.
const absent = renderTracked(ctx => choose(ctx.props) ?? 'absent', {props: {}});
assert.equal(absent.tree, 'absent');
assert.deepEqual(absent.dependencies, [['value', ['props', 'state']]]);
assert.deepEqual([gates, yesCalls, noCalls], [0, 0, 0]);

// Track the gate and the active branch only. Invalid inactive values are not inspected.
const positive = {enabled: true, count: 9007199254740993n, amount: 0.25,
  get label() { inactiveReads++; throw new Error('inactive label'); }};
const active = renderTracked(ctx => choose(ctx.props), {props: {state: positive, unrelated: 5}});
assert.equal(active.tree, '9007199254740993:0.25');
assert.deepEqual(active.dependencies, [['value', ['props', 'state']], ['value', ['props', 'state', 'enabled']],
  ['value', ['props', 'state', 'count']], ['value', ['props', 'state', 'amount']]]);
assert.deepEqual([gates, yesCalls, noCalls, inactiveReads], [1, 1, 0, 0]);

// A fresh tracked evaluation replaces the previous branch's dependency set.
const inactive = renderTracked(ctx => choose(ctx.props), {props: {state: {enabled: false, label: 'off'}}});
assert.equal(inactive.tree, 'off');
assert.deepEqual(inactive.dependencies, [['value', ['props', 'state']], ['value', ['props', 'state', 'enabled']],
  ['value', ['props', 'state', 'label']]]);
assert.deepEqual([gates, yesCalls, noCalls], [2, 1, 1]);
assert.throws(() => choose({state: {enabled: true, amount: 1}}), TypeError);
assert.throws(() => choose({state: {enabled: 'yes', label: 'off'}}), TypeError);
const notBoolean = projection.select(['amount'], amount => amount);
assert.throws(() => projection.branch(notBoolean, yes, no)({state: {amount: 1}}), TypeError);
assert.equal(choose({}), undefined);
assert.equal(choose({state: {enabled: false, label: 'remounted'}}), 'remounted');

// Nested branches read no inner gate when the outer gate selects the other branch.
const detail = projection.select(['detail'], value => value);
const nested = projection.branch(enabled, projection.branch(detail, yes, no), no);
const outerOff = renderTracked(ctx => nested(ctx.props), {props: {state: {enabled: false, label: 'closed'}}});
assert.equal(outerOff.tree, 'closed');
assert.deepEqual(outerOff.dependencies, inactive.dependencies);
const innerOff = renderTracked(ctx => nested(ctx.props), {props: {state: {enabled: true, detail: false, label: 'brief'}}});
assert.equal(innerOff.tree, 'brief');
assert.deepEqual(innerOff.dependencies, [['value', ['props', 'state']], ['value', ['props', 'state', 'enabled']],
  ['value', ['props', 'state', 'detail']], ['value', ['props', 'state', 'label']]]);

// Structurally equal projections are not interchangeable, and arbitrary callbacks
// cannot bypass the plan's admission boundary.
const foreign = mounted.project({name: 'state'}, {enabled: 'boolean'});
assert.throws(() => projection.branch(foreign.select(['enabled'], value => value), yes, no), TypeError);
assert.throws(() => projection.branch(enabled, () => 'foreign', no), TypeError);
assert.throws(() => projection.branch(enabled, yes, null), TypeError);

// Reused virtual-row plans read only the addressed row projection, not the window
// offset or another instance's fields. A removed row produces no computed value.
const rows = mounted.project({prefix: 'row/'}, {enabled: 'boolean', label: 'theme', count: 'long'});
const row = rows.branch(rows.select(['enabled'], v => v), rows.select(['count'], String), rows.select(['label'], v => v));
const window = {'row/a': {enabled: true, count: 7}, 'row/b': {enabled: false, label: 'b'}};
assert.equal(row(window, 'a'), '7');
assert.equal(row(window, 'b'), 'b');
assert.equal(row(window, 'c'), undefined);
const oneRow = renderTracked(ctx => row(ctx.props, 'b'), {props: window});
assert.deepEqual(oneRow.dependencies, [['value', ['props', 'row/b']], ['value', ['props', 'row/b', 'enabled']],
  ['value', ['props', 'row/b', 'label']]]);

// The existing native program and its JS selector share one projection contract.
// Reading the conditional native writer does not read the native scalar input.
const program = mounted.program({name: 'state'}, {ready: 'boolean', amount: {field: 1, unit: 'scalar'}, label: 'theme'},
  inputs => ({opacity: {destination: 'runtimeOpacity', expression: inputs.amount, fallback: 1,
    when: {field: 'ready', equals: true}}}));
const programChoose = program.branch(program.select(['ready'], v => v), program.select(['amount'], v => String(v)),
  program.select(['label'], v => v));
const programProps = {state: {ready: true, amount: 0.5}};
assert.equal(programChoose(programProps), '0.5');
assert.equal(program.attributes(programProps).meta.nativeScalars[0].id, 'opacity');
assert.deepEqual(program.attributes({state: {ready: false}}).meta, {});
assert.deepEqual(program.attributes({}).meta, {});
const native = renderTracked(ctx => program.attributes(ctx.props), {props: programProps});
assert.deepEqual(native.dependencies, [['value', ['props', 'state']], ['value', ['props', 'state', 'ready']]]);

// Bound both nesting depth and worst-case composed work; DAG reuse cannot amplify
// the number of evaluations without limit. No computation runs during compilation.
let deep = enabled;
for (let i = 0; i < 31; i++) deep = projection.branch(enabled, deep, enabled);
assert.throws(() => projection.branch(enabled, deep, enabled), RangeError);
let wide = enabled;
for (let i = 0; i < 6; i++) wide = projection.branch(wide, wide, wide);
assert.throws(() => projection.branch(wide, wide, wide), RangeError);
console.log('mounted conditional selector fixtures');
