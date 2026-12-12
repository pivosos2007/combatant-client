/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const source = await readFile(new URL('../../src/main/resources/assets/combatant/ui/api/actions.js', import.meta.url), 'utf8');
const { actions } = await import('data:text/javascript;base64,' + Buffer.from(source).toString('base64'));
let assertions = 0;
function eq(actual, expected) { assert.equal(actual, expected); assertions++; }
function reject(fn, error = TypeError) { assert.throws(fn, error); assertions++; }

eq(Object.isFrozen(actions), true);
eq(actions.mounted('toggle'), '@mounted.toggle');
eq(actions.mounted('_'), '@mounted._');
eq(actions.mounted('A0-b_C'), '@mounted.A0-b_C');
eq(actions.mounted('a'.repeat(64)), '@mounted.' + 'a'.repeat(64));
eq(actions.mounted('toggle', { hops: -0, argument: '' }), '@mounted.toggle');
eq(actions.mounted('toggle', { hops: undefined, argument: undefined }), '@mounted.toggle');
eq(actions.mounted('toggle', Object.assign(Object.create(null), { hops: 2, argument: 'a:b.c😀' })), '@mounted.2.toggle:a:b.c😀');
for (let hops = 0; hops <= 255; hops++) {
  eq(actions.mounted('open', { hops }), '@mounted.' + (hops ? hops + '.' : '') + 'open');
  eq(actions.mounted('open', { hops, argument: '  a:b😀' }), '@mounted.' + (hops ? hops + '.' : '') + 'open:  a:b😀');
}
for (const name of ['', ' ', 'a'.repeat(65), '1a', '-a', 'a.b', 'a:b', 'a\n', 'a\r', 'a\t', 'a b', 'é', '😀', '@mounted', '@mounted$1', null, undefined, 1, {}, new String('a')]) {
  reject(() => actions.mounted(name));
}
for (const hops of [-1, 256, 1.5, NaN, Infinity, -Infinity, '1', 1n, true, null, {}, new Number(1)]) {
  reject(() => actions.mounted('open', { hops }), RangeError);
}
for (const argument of [null, 1, 1n, true, [], {}, new String('a')]) reject(() => actions.mounted('open', { argument }));
for (let code = 0; code <= 0x20; code++) {
  reject(() => actions.mounted('open', { argument: 'value' + String.fromCharCode(code) }));
  eq(actions.mounted('open', { argument: String.fromCharCode(code) + 'value' }), '@mounted.open:' + String.fromCharCode(code) + 'value');
}
for (const argument of ['a:b:c', 'é😀', '\u00a0', '\ufeff', 'a\u0000b', 'a\n b']) {
  eq(actions.mounted('open', { argument }), '@mounted.open:' + argument);
}
for (const options of [null, [], 1, '1', true, () => {}, new Date(), Object.create({ hops: 2 }), { typo: true }, { [Symbol('hops')]: 2 }]) {
  reject(() => actions.mounted('open', options));
}
let reads = 0;
eq(actions.mounted('open', { get hops() { reads++; return 3; }, get argument() { reads++; return 'id'; } }), '@mounted.3.open:id');
eq(reads, 2);
console.log(`Mounted action reference assertions: ${assertions}`);
