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

const removed = ['materialMode', 'materialAccent', 'glassOptics', 'glassTint', 'glassIce', 'iceSeed',
  'structureMode', 'structureCellSize'];
for (const key of removed) {
  assert.equal(ui.contract.styleKeys.includes(key), false, key);
  assert.equal(Object.hasOwn(globalThis.__combatant_ui_contract.styleKeys, key), false);
  assert.equal(globalThis.__combatant_ui_contract.styleKeys.includes(key), false, key);
}
assert.ok(ui.contract.styleKeys.includes('liquidGlass'));
assert.ok(ui.contract.styleKeys.includes('opacity'));

// Shape-specific material/glass/ice/structure fields remain props on the shape node.
const shape = ui.shape({ key: 'material-shape', shape: 'primitive', materialMode: 'voronoi',
  materialAccent: '#FF123456', glassOptics: 'etched-glass', glassTint: '#80FFFFFF', iceSeed: 3,
  structureMode: 'voronoi', structureCellSize: 12 });
assert.equal(shape.props.materialMode, 'voronoi');
assert.equal(shape.props.materialAccent, '#FF123456');
assert.equal(shape.props.glassOptics, 'etched-glass');
assert.equal(shape.props.glassTint, '#80FFFFFF');
assert.equal(shape.props.iceSeed, 3);
assert.equal(shape.props.structureMode, 'voronoi');
assert.equal(shape.props.structureCellSize, 12);
for (const key of removed) assert.equal(Object.hasOwn(shape.style, key), false, key);

// Inline style keeps its generic style contract; no silently ignored material style fields.
const inline = ui.shape({ key: 'styled', style: { liquidGlass: true, opacity: .5 } });
assert.equal(inline.style.liquidGlass, true);
assert.equal(inline.style.opacity, .5);
for (const key of removed) {
  const fn = () => ui.shape({ key: 'invalid-style', style: { [key]: key === 'glassOptics' ? 'etched-glass'
    : key === 'materialAccent' || key === 'glassTint' ? '#80FFFFFF' : key.endsWith('Seed') || key.endsWith('CellSize') ? 3 : 'voronoi' } });
  if (globalThis.__combatant_ui_validation) assert.throws(fn, TypeError, key);
  else fn();
}
console.log(`Style shape-prop parity: ${globalThis.__combatant_ui_validation ? 'strict' : 'release'} OK`);
