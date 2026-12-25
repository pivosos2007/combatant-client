/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('ui.contract.json', api), 'utf8'));
const strict = process.argv.includes('--strict');
globalThis.__combatant_ui_validation = strict;
const { ui } = await import(new URL('ui.js', api));

const LAYER_STYLE_KEYS = [
  'layer', 'zIndex', 'layerClip',
  'translateX', 'translateY', 'scale', 'transformOriginX', 'transformOriginY',
];

for (const key of LAYER_STYLE_KEYS) {
  assert.ok(ui.contract.styleKeys.includes(key), `runtime contract exposes ${key}`);
}
assert.equal(globalThis.__combatant_ui_contract.styleValues.layerClip.join(','), 'none,bounds,rounded');

const card = ui.panel({
  key: 'card',
  layer: true,
  zIndex: -2,
  layerClip: 'ROUNDED',
  translateX: 12.5,
  translateY: -4,
  scale: 0.9,
  transformOriginX: '25%',
  transformOriginY: 'bottom',
  style: { borderRadius: 16, opacity: 0.5 },
});
assert.equal(card.style.layer, true);
assert.equal(card.style.zIndex, -2);
assert.equal(card.style.layerClip, 'rounded');
assert.equal(card.style.translateX, 12.5);
assert.equal(card.style.translateY, -4);
assert.equal(card.style.scale, 0.9);
assert.equal(card.style.transformOriginX, '25%');
assert.equal(card.style.transformOriginY, 'bottom');
assert.equal(card.style.opacity, 0.5);
assert.equal(card.style.borderRadius, 16);

const nodeTransform = ui.shape({
  key: 'node', shape: 'rounded', fill: '#FFFFFFFF',
  style: { translateX: 0, translateY: 0, scale: 1, transformOriginX: 'left', transformOriginY: 'top' },
});
assert.equal(nodeTransform.style.layer, undefined);
assert.equal(nodeTransform.style.transformOriginX, 'left');

const layeredStyle = ui.style({ zIndex: 4 }, { layer: true, layerClip: 'bounds' });
const merged = ui.panel({ key: 'merged', style: layeredStyle });
assert.equal(merged.style.layer, true);
assert.equal(merged.style.zIndex, 4);
assert.equal(merged.style.layerClip, 'bounds');

const rejected = [
  ['non-boolean layer', () => ui.panel({ layer: 'yes' })],
  ['fractional zIndex', () => ui.panel({ layer: true, zIndex: 1.5 })],
  ['out-of-range zIndex', () => ui.panel({ layer: true, zIndex: 100001 })],
  ['zIndex without layer', () => ui.panel({ zIndex: 2 })],
  ['unknown layerClip', () => ui.panel({ layer: true, layerClip: 'stencil' })],
  ['layerClip without layer', () => ui.panel({ layerClip: 'rounded' })],
  ['zero scale', () => ui.panel({ scale: 0 })],
  ['negative scale', () => ui.panel({ scale: -1 })],
  ['NaN scale', () => ui.panel({ scale: NaN })],
  ['non-finite translate', () => ui.panel({ translateX: Infinity })],
  ['string translate', () => ui.panel({ translateY: '4px' })],
  ['invalid origin keyword', () => ui.panel({ transformOriginX: 'top' })],
  ['wrong-axis origin', () => ui.panel({ transformOriginY: 'left' })],
  ['invalid origin unit', () => ui.panel({ transformOriginX: '12em' })],
  ['non-finite origin', () => ui.panel({ transformOriginY: NaN })],
];
for (const [label, create] of rejected) {
  if (strict) assert.throws(create, TypeError, label);
  else assert.doesNotThrow(create, label);
}
console.log(`layer transform contract: ${LAYER_STYLE_KEYS.length} style keys, ${rejected.length} validation cases (${strict ? 'strict' : 'release'})`);
