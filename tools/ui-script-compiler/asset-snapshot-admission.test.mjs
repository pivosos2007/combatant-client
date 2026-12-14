/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { test } from 'node:test';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { assets } = await import(new URL('assets.js', api));
const { ui } = await import(new URL('ui.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));
const request = assets.request('custom-media', 'original', 20, 30);
const metadata = { kind: 'texture', id: 'resolved', availability: 'ready', generation: 3,
  revision: 9007199254740993n, intrinsicWidth: 24, intrinsicHeight: 32,
  sampling: 'linear', colorEncoding: 'unspecified' };
const noDraw = () => { throw new Error('Unexpected ready branch'); };

for (const key of Object.keys(metadata)) {
  test(`metadata rejects accessor ${key} without invocation`, () => {
    let calls = 0;
    const view = { ...metadata };
    Object.defineProperty(view, key, { enumerable: true, get() { calls++; return metadata[key]; } });
    assert.throws(() => assets.read(view), TypeError);
    assert.equal(calls, 0);
  });
  test(`metadata rejects nonenumerable ${key}`, () => {
    const view = { ...metadata };
    Object.defineProperty(view, key, { enumerable: false });
    assert.throws(() => assets.present(request, view, () => null), TypeError);
  });
}
for (const key of Object.keys(request)) {
  test(`request rejects accessor ${key} without invocation`, () => {
    let calls = 0;
    const input = { ...request };
    Object.defineProperty(input, key, { enumerable: true, get() { calls++; return request[key]; } });
    assert.throws(() => assets.present(input, null, noDraw), TypeError);
    assert.equal(calls, 0);
  });
}
test('metadata rejects inconsistent observed field', () => {
  const view = new Proxy(metadata, { get(t, k, r) {
    return k === 'availability' ? 'pending' : Reflect.get(t, k, r);
  } });
  assert.throws(() => assets.present(request, view, () => null), TypeError);
});
test('request rejects inconsistent observed field', () => {
  const input = new Proxy({ ...request }, { get(t, k, r) {
    return k === 'asset' ? 'wrong' : Reflect.get(t, k, r);
  } });
  assert.throws(() => assets.present(input, metadata, () => null), TypeError);
});
test('ready callback receives frozen validated metadata and the original request', () => {
  const view = { ...metadata };
  assets.present(request, view, (req, snapshot) => {
    assert.equal(req, request);
    assert.equal(Object.isFrozen(snapshot), true);
    view.revision = 1;
    assert.equal(snapshot.revision, metadata.revision);
    assert.equal(snapshot.availability, 'ready');
    return null;
  });
});
test('placeholder dimensions and snapshot share validated values', () => {
  const view = { ...metadata, availability: 'pending' };
  assets.present(request, view, noDraw, (snapshot, width, height) => {
    assert.equal(Object.isFrozen(snapshot), true);
    view.intrinsicWidth = 12;
    assert.equal(snapshot.intrinsicWidth, 24);
    assert.equal(width, 24);
    assert.equal(height, 32);
  });
});
test('read preserves validated input identity', () => assert.equal(assets.read(metadata), metadata));
test('tracked presentation observes exact metadata fields, not record keys or unrelated props', () => {
  const observed = renderTracked(ctx => assets.present(ctx.props.request, ctx.props.meta,
    req => ui.image({ asset: req.asset, assetType: req.assetType }), () => null),
    { props: { request: { ...request }, meta: { ...metadata }, unrelated: 1 } });
  assert.equal(observed.tree.props.asset, 'original');
  for (const key of Object.keys(metadata)) {
    assert.equal(observed.dependencies.some(([kind, path]) =>
      kind === 'value' && path.join('.') === `props.meta.${key}`), true);
  }
  assert.equal(observed.dependencies.some(([kind, path]) =>
    kind === 'keys' || path.join('.') === 'props.unrelated'), false);
});
