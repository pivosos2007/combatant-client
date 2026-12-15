/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { test } from 'node:test';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { portal } = await import(new URL('portal.js', api));
const { menu } = await import(new URL('menu.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

for (const [name, opening, record] of [
  ['portal', p => portal.opening(p), { width: 60, height: 30, gap: 4 }],
  ['menu', p => menu.opening(60, 30, p), { gap: 4 }],
]) {
  test(`${name}: complete immutable declaration`, () => {
    const x = opening(record);
    assert.equal(x.width, 60);
    assert.equal(x.height, 30);
    assert.equal(x.gap, 4);
    assert.equal(Object.keys(x).length, 13);
    assert.ok(Object.isFrozen(x));
  });
  test(`${name}: tracked scalar policy changes are observed`, () => {
    const a = renderTracked(ctx => opening(ctx.props), { props: record });
    assert.ok(a.dependencies.some(([kind, path]) => kind === 'value' && path.join('.') === 'props.gap'));
    const b = renderTracked(ctx => opening(ctx.props), { props: { ...record, gap: 8 } });
    assert.equal(a.tree.gap, 4);
    assert.equal(b.tree.gap, 8);
  });
  test(`${name}: inconsistent proxy data is rejected`, () => {
    let reads = 0;
    const p = new Proxy(record, { get(t, k, r) {
      if (k === 'gap') { reads++; return 8; }
      return Reflect.get(t, k, r);
    } });
    assert.throws(() => opening(p), TypeError);
    assert.equal(reads, 1);
  });
  test(`${name}: accessors are rejected without evaluation`, () => {
    let reads = 0;
    const p = Object.defineProperty({ ...record }, 'gap', { enumerable: true, get() { reads++; return 2; } });
    assert.throws(() => opening(p), TypeError);
    assert.equal(reads, 0);
  });
  test(`${name}: invalid keys are rejected before value observation`, () => {
    let reads = 0;
    const p = new Proxy({ ...record, unknown: 1 }, { get(t, k, r) { reads++; return Reflect.get(t, k, r); } });
    assert.throws(() => opening(p), TypeError);
    assert.equal(reads, 0);
  });
  test(`${name}: options have one own-key snapshot`, () => {
    let scans = 0;
    const p = new Proxy(record, { ownKeys(t) { scans++; return Reflect.ownKeys(t); } });
    assert.equal(opening(p).gap, 4);
    assert.equal(scans, 1);
  });
}

test('menu: owned fields are rejected before value observation', () => {
  let reads = 0;
  const p = new Proxy({ mode: 'modal', gap: 4 }, { get(t, k, r) { reads++; return Reflect.get(t, k, r); } });
  assert.throws(() => menu.opening(60, 30, p), TypeError);
  assert.equal(reads, 0);
});
