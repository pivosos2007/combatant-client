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
const { dimension: d } = await import(new URL('dimension.js', api));

const logical = d.clamp(d.add(d.dp(12), d.scale(d.dp(8), 3)), d.dp(16), d.dp(32));
assert.equal(d.extent(logical), 32);
assert.equal(d.extent(d.max(d.dp(0), d.subtract(d.dp(2), d.dp(5)))), 0);
assert.equal(d.extent(d.min(d.dp(3), d.dp(9))), 3);
assert.equal(d.extent(d.lerp(d.dp(0), d.dp(40), .25)), 10);
assert.equal(d.extent(d.lerp(d.dp(-1e308), d.dp(1e308), .5)), 0);
assert.equal(d.extent(d.scale(d.percent(50), .5)), '25%');
assert.equal(d.extent(d.percent(1e-8)), '0.00000001%');
assert.equal(d.extent(d.percent(1e21)), '1000000000000000000000%');
assert.equal(d.extent(d.dp(-0)), 0);
assert.equal(d.track(d.add(d.fr(1), d.fr(2))), '3fr');
assert.equal(d.track(d.dp(8)), '8');
assert(Object.isFrozen(logical));
assert.throws(() => d.extent({ ...logical }), TypeError);
assert.throws(() => d.add(d.dp(1), d.percent(1)), TypeError);
assert.throws(() => d.clamp(d.dp(1), d.dp(0), d.fr(2)), TypeError);
assert.throws(() => d.clamp(d.dp(1), d.dp(2), d.dp(0)), RangeError);
assert.throws(() => d.lerp(d.dp(0), d.dp(1), 2), RangeError);
assert.throws(() => d.scale(d.dp(Number.MIN_VALUE), .1), RangeError);
assert.throws(() => d.add(d.dp(1e308), d.dp(1e308)), TypeError);
for (const value of [-1, 1e39, Number.MIN_VALUE]) assert.throws(() => d.extent(d.dp(value)), RangeError);
assert.throws(() => d.extent(d.percent(1e-50)), RangeError);
assert.throws(() => d.track(d.fr(0)), RangeError);
assert.throws(() => d.extent(d.fr(1)), TypeError);
assert.throws(() => d.track(d.percent(50)), TypeError);

const node = ui.panel({ key: 'root', children: [ui.text('HUD')] });
const fields = { width: logical, minWidth: d.dp(16), height: 'fit', flexBasis: d.percent(50), flexGrow: 1 };
const modifier = d.frame(fields);
fields.width = d.dp(100);
const expected = layout.frame({ width: 32, minWidth: 16, height: 'fit', flexBasis: '50%', flexGrow: 1 })(node);
const actual = modifier(node);
assert.deepEqual(actual, expected);
assert.equal(actual.key, node.key);
assert.equal(actual.children, node.children);
assert.throws(() => d.frame({ minWidth: d.dp(30), maxWidth: d.dp(20) }), RangeError);
assert.throws(() => d.frame({ aspectRatio: d.dp(1) }), TypeError);
assert.throws(() => d.frame({ width: d.fr(1) }), TypeError);
let getter = false;
assert.throws(() => d.frame({ get width() { getter = true; return d.dp(1); } }), TypeError);
assert.equal(getter, false);
const plan = gridAreas.define([['hud', 'main']], { columns: [d.track(d.dp(32)), d.track(d.fr(1))] });
assert.equal(plan.container(node).style.gridTemplateColumns, '32 1fr');
assert.equal(plan.item('main')(node).style.gridColumn, 1);
