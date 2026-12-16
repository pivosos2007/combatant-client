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
const { styleSlots } = await import(new URL('style-slots.js', api));

const definition = {
  slots: ['root', 'label'],
  base: { root: { padding: 2, paddingLeft: 3 }, label: { fontSize: 12 } },
  variants: {
    density: { compact: { root: { paddingX: 4 } }, regular: {} },
    selected: { yes: { label: { fontScale: 1.5 } }, no: {} },
  },
  defaults: { density: 'compact', selected: 'no' },
  compound: [
    { when: { density: 'compact', selected: 'yes' }, slots: { root: { paddingRight: 8 } } },
    { when: { selected: 'yes' }, slots: { label: { fontSize: 16 } } },
  ],
};
const resolve = styleSlots.define(definition);
const root = ui.styleRecipe({ base: definition.base.root,
  variants: { density: { compact: { paddingX: 4 }, regular: {} }, selected: { yes: {}, no: {} } },
  defaults: definition.defaults, compound: [{ when: definition.compound[0].when, style: { paddingRight: 8 } }] });
const label = ui.styleRecipe({ base: definition.base.label,
  variants: { density: { compact: {}, regular: {} }, selected: { yes: { fontScale: 1.5 }, no: {} } },
  defaults: definition.defaults, compound: [{ when: { selected: 'yes' }, style: { fontSize: 16 } }] });
const layers = { theme: { root: { padding: 6 }, label: { fontScale: 2 } }, override: { root: { paddingLeft: 9 } } };
for (const selection of [undefined, {}, { density: 'regular' }, { selected: 'yes' }, { density: 'regular', selected: 'yes' }]) {
  for (const options of [undefined, layers]) {
    const result = resolve(selection, options);
    assert.deepEqual(result.root, root(selection, options && { theme: options.theme.root, override: options.override.root }));
    assert.deepEqual(result.label, label(selection, options && { theme: options.theme.label }));
    assert.ok(Object.isFrozen(result));
    const node = ui.panel({ key: 'root', style: { margin: 3 } });
    const updated = ui.modify(node, ui.styleModifier(result.root));
    assert.equal(updated.key, node.key);
    assert.equal(updated.type, node.type);
    assert.equal(updated.children, node.children);
  }
}
const first = resolve();
first.root.paddingLeft = 99;
assert.equal(resolve().root.paddingLeft, 4);
definition.base.root.paddingLeft = 100;
definition.variants.density.compact.root.paddingX = 100;
assert.equal(resolve().root.paddingLeft, 4);
assert.throws(() => resolve({ density: 'unknown' }), TypeError);
assert.throws(() => resolve({ typo: 'yes' }), TypeError);
assert.throws(() => resolve({}, { override: { missing: {} } }), TypeError);
assert.throws(() => resolve({}, { typo: {} }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root', 'root'] }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], base: { typo: {} } }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], variants: { state: { yes: { typo: {} } } } }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], variants: { state: {} } }), RangeError);
assert.throws(() => styleSlots.define({ slots: ['root'], variants: null }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], variants: { state: { yes: undefined } } }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], variants: { state: { yes: {} } }, compound: [{ when: { state: 'yes' } }] }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], compound: [{ when: {}, slots: {} }] }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], base: { root: { unknownField: 3 } } }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], get base() { throw new Error('must not read accessor'); } }), TypeError);
const special = styleSlots.define({ slots: ['__proto__', 'constructor'], base: { ['__proto__']: { padding: 3 } } })();
assert.equal(Object.getPrototypeOf(special), null);
assert.equal(special.__proto__.paddingLeft, 3);
assert.ok(Object.hasOwn(special, 'constructor'));
