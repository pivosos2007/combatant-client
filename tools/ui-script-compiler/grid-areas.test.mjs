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
const { layout } = await import(new URL('layout.js', api));
const { gridAreas } = await import(new URL('grid-areas.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

const matrix = [['header', 'header'], ['side', 'main'], ['footer', 'footer']];
const columns = [80, '1fr'];
const wide = gridAreas.define(matrix, { columns, rows: [20, '1fr', 16], gap: 4 });
const narrow = gridAreas.define([['header'], ['main'], ['side'], ['footer']], { gap: 2 });
assert.deepEqual(wide.names, ['header', 'side', 'main', 'footer']);
assert.deepEqual([wide.rowCount, wide.columnCount], [3, 2]);
assert(Object.isFrozen(wide) && Object.isFrozen(wide.names));
assert.equal(wide.item('header'), wide.item('header'));
matrix[0][0] = 'changed'; columns[0] = 999;
const original = ui.panel({ key: 'main', style: { padding: 3 }, children: ui.text('status') });
const grid = wide.container(original);
assert.equal(grid.style.gridTemplateColumns, '80 1fr');
assert.equal(grid.style.gridTemplateRows, '20 1fr 16');
assert.equal(grid.style.gap, 4);
assert.equal(narrow.container(original).style.gridTemplateColumns, '1fr');
assert.equal(narrow.container(original).style.gridTemplateRows, 'auto auto auto auto');
const verify = (plan, name, row, column, rowSpan, columnSpan) => {
  const placed = ui.modify(original, plan.item(name));
  assert.deepEqual(placed.style, layout.gridItem({ row, column, rowSpan, columnSpan })(original).style);
  for (const field of ['key', 'type', 'props', 'meta', 'children', 'events']) assert.equal(placed[field], original[field]);
  assert.equal(placed.style.paddingLeft, original.style.paddingLeft);
};
verify(wide, 'header', 0, 0, 1, 2);
verify(wide, 'main', 1, 1, 1, 1);
verify(wide, 'footer', 2, 0, 1, 2);
verify(narrow, 'main', 1, 0, 1, 1);
const tower = gridAreas.define([['a', '.'], ['a', 'b'], ['a', 'b']]);
verify(tower, 'a', 0, 0, 3, 1);
verify(tower, 'b', 1, 1, 2, 1);
verify(gridAreas.define([['__proto__', 'constructor']]), '__proto__', 0, 0, 1, 1);
assert.throws(() => wide.item('missing'), RangeError);
assert.throws(() => wide.item('.'), RangeError);
assert.throws(() => wide.container(ui.text('not a container')), /Container flow/);
const jsx = ui.h('panel', { key: 'main', style: { padding: 3 } });
assert.deepEqual(wide.item('main')(jsx).style, wide.item('main')(ui.panel({ key: 'main', style: { padding: 3 } })).style);
assert.deepEqual(wide.container(original).style, layout.grid({ columns: '80 1fr', rows: '20 1fr 16', gap: 4 })(original).style);

for (const bad of [[], [[]], [['a'], ['a', 'b']], [['a', 'a'], ['a', '.']], [['a', '.'], ['.', 'a']],
  [['a', 'b', 'a']], [['.']], [['a b']], [['']], [[1]], [[null]], [new Array(1)], new Array(1),
  [Array(257).fill('a')], Array(257).fill(['a'])]) assert.throws(() => gridAreas.define(bad));
for (const bad of [{ columns: 'none' }, { columns: '1fr 1fr' }, { rows: [] }, { rows: null },
  { columns: [new Array(1)] }, { rows: ['auto auto'] }, { columns: '0fr' }, { gap: -1 }, { surprise: 1 }])
  assert.throws(() => gridAreas.define([['a']], bad));
let getter = 0;
const accessor = Object.defineProperty([], '0', { enumerable: true, get() { getter++; return 'a'; } });
assert.throws(() => gridAreas.define([accessor]), TypeError);
assert.throws(() => gridAreas.define([['a']], { get gap() { getter++; return 0; } }), TypeError);
assert.equal(getter, 0);
const validRepeated = gridAreas.define([['a', 'b']], { columns: layout.track.repeat(2, '1fr') });
assert.equal(validRepeated.container(original).style.gridTemplateColumns, '1fr 1fr');

const middle = gridAreas.define([['header', 'header'], ['main', 'main'], ['side', 'footer']]);
const rules = [{ minWidth: 480, minHeight: 100, plan: wide }, { minWidth: 320, plan: middle }];
const select = gridAreas.adaptive(narrow, rules);
rules[0].minWidth = 0; rules[0].plan = middle; rules.length = 0;
assert.equal(select(480, 100), wide);
assert.equal(select(480 - 1e-8, 100), wide);
assert.equal(select(480, 99), middle);
assert.equal(select(320, 0), middle);
assert.equal(select(319, 200), narrow);
assert.equal(select(600, 400), wide);
assert.equal(gridAreas.adaptive(wide, [])(0, 0), wide);
assert.throws(() => select(-Number.MIN_VALUE, 0), TypeError);
assert.throws(() => select(0, Infinity), TypeError);
assert.throws(() => gridAreas.adaptive(wide, [{ plan: narrow }]), TypeError);
assert.throws(() => gridAreas.adaptive(wide, [{ minWidth: 480, maxWidth: 480 + 1e-8, plan: narrow }]), RangeError);
assert.throws(() => gridAreas.adaptive(wide, [{ minWidth: 1, plan: tower }]), RangeError);
assert.throws(() => gridAreas.adaptive(wide, [{ minWidth: 1, plan: { ...narrow } }]), TypeError);
assert.throws(() => gridAreas.adaptive({ ...wide }, []), TypeError);
assert.throws(() => gridAreas.adaptive(wide, new Array(1)), TypeError);
assert.throws(() => gridAreas.adaptive(wide, Array(257).fill({ minWidth: 1, plan: narrow })), RangeError);
const tracked = renderTracked(ctx => select(ctx.props.width, ctx.props.height).item('main')(original),
  { props: { width: 480, height: 100 } });
assert.equal(tracked.tree.style.gridColumn, 1);
for (const field of ['width', 'height'])
  assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' && path.join('.') === `props.${field}`));
console.log('grid area authoring fixtures');
