/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
const schemaUrl = new URL('../../tools/ui-script-compiler/ui.schema.json', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { renderTracked } = await import(new URL('dependency_tracking.js', api));
const { materials } = await import(new URL('materials.js', api));

const metadata = {
  id: 'test:material/family',
  parameters: [
    { name: 'strength', unit: 'FRACTION', kind: 'float', defaultValue: .5, range: [0, 1] },
    { name: 'tint', unit: 'ARGB', kind: 'argb', defaultValue: -1, range: null },
    { name: 'enabled', unit: 'VALUE', kind: 'bool', defaultValue: true, range: null },
  ],
  defaultInputs: { lighting: 'CAPTURED_SCENE', explicitBackdrop: false, materialTexture: false },
};
const entry = { path: [{ key: 'root', type: 'panel' }, { key: 'surface', type: 'panel' }], material: metadata };

// A1-005 surface metadata stays distinct from a same-named application prop.
const observed = renderTracked(ctx => {
  const has = 'surfaceMaterials' in ctx;
  const snapshot = ctx.surfaceMaterials;
  const revision = typeof snapshot.revision === 'bigint' ? String(snapshot.revision) : snapshot.revision;
  const entries = snapshot.entries;
  const first = entries[0];
  const family = materials.define(first.material);
  const decoded = family.overrides({ strength: .25, tint: '#80123456', enabled: false });
  const mutated = first.material;
  return {
    has, revision, count: entries.length,
    path: first.path.map(part => `${part.key}:${part.type}`).join('/'),
    id: family.metadata.id, strength: decoded.strength, tint: decoded.tint, enabled: decoded.enabled,
    props: ctx.props.surfaceMaterials, materialId: mutated.id,
  };
}, {
  props: { surfaceMaterials: 'application field' },
  surfaceMaterials: { revision: 9007199254740993n, entries: [entry] },
});
assert.deepEqual(observed.tree, {
  has: true, revision: '9007199254740993', count: 1, path: 'root:panel/surface:panel',
  id: 'test:material/family', strength: Math.fround(.25), tint: 0x80123456 | 0, enabled: false,
  props: 'application field', materialId: 'test:material/family',
});
const dependencyKeys = observed.dependencies.map(([kind, path]) => `${kind}:${path.join('.')}`);
for (const expected of ['has:surfaceMaterials', 'value:surfaceMaterials.revision',
  'value:surfaceMaterials.entries.length', 'value:props.surfaceMaterials']) {
  assert.ok(dependencyKeys.includes(expected), `missing dependency ${expected}`);
}
assert.ok(dependencyKeys.some(key => key.startsWith('value:surfaceMaterials.entries.0.material.parameters')));

// Missing context field and explicitly bound empty entries are different states.
const absent = renderTracked(ctx => ({
  has: 'surfaceMaterials' in ctx,
  missing: ctx.surfaceMaterials === undefined,
  props: ctx.props.surfaceMaterials,
}), { props: { surfaceMaterials: 'application field' } });
assert.deepEqual(absent.tree, { has: false, missing: true, props: 'application field' });
const empty = renderTracked(ctx => ({
  has: 'surfaceMaterials' in ctx,
  revision: String(ctx.surfaceMaterials.revision),
  entries: ctx.surfaceMaterials.entries.length,
  props: ctx.props.surfaceMaterials,
}), { props: { surfaceMaterials: 'application field' }, surfaceMaterials: { revision: 1, entries: [] } });
assert.deepEqual(empty.tree, { has: true, revision: '1', entries: 0, props: 'application field' });
assert.ok(empty.dependencies.some(([kind, path]) => kind === 'has' &&
  JSON.stringify(path) === JSON.stringify(['surfaceMaterials'])));

// Safe range revisions stay numbers; larger exact revisions stay bigint in the tracked route.
const small = renderTracked(ctx => ctx.surfaceMaterials.revision, {
  props: {}, surfaceMaterials: { revision: 9007199254740991, entries: [] },
});
assert.equal(small.tree, 9007199254740991);
assert.equal(typeof small.tree, 'number');
const large = renderTracked(ctx => ctx.surfaceMaterials.revision, {
  props: {}, surfaceMaterials: { revision: 9007199254740993n, entries: [] },
});
assert.equal(large.tree, 9007199254740993n);
assert.equal(typeof large.tree, 'bigint');

// Canonical schema and generated declarations expose the same contract used by A1-005.
const schema = JSON.parse(await readFile(schemaUrl, 'utf8'));
assert.deepEqual(schema.surfaceMaterials.pathSegment.map(field => [field.key, field.type]),
  [['key', 'string'], ['type', 'UiNodeType']]);
assert.equal(schema.surfaceMaterials.revisionType, 'UiInt64');
assert.equal(schema.surfaceMaterials.materialType, 'UiMaterialMetadata');
const contextField = schema.renderContext.find(field => field.key === 'surfaceMaterials');
assert.equal(contextField.type, 'UiSurfaceMaterials');
assert.equal(contextField.optional, true);
const declared = await readFile(new URL('ui.d.ts', api), 'utf8');
for (const token of ['UiSurfaceMaterialPathSegment', 'UiSurfaceMaterialEntry', 'UiSurfaceMaterials',
  'revision: UiInt64', 'entries: readonly UiSurfaceMaterialEntry[]', 'surfaceMaterials?: UiSurfaceMaterials']) {
  assert.ok(declared.includes(token), `missing generated declaration ${token}`);
}

console.log(`Surface materials contract: ${globalThis.__combatant_ui_validation ? 'strict' : 'release'} OK`);
