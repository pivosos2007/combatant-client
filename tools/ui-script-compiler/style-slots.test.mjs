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

// Authoring arrays are data, not executable iteration protocols. Declared lengths
// and indices determine both the slot budget and the compound precedence.
const regionsWithIterator = ['root'];
Object.defineProperty(regionsWithIterator, Symbol.iterator, {
  get() { throw new Error('must not inspect custom iterator'); },
});
const conditionsWithIterator = [
  { when: { state: 'yes' }, slots: { root: { padding: 2 } } },
  { when: { state: 'yes' }, slots: { root: { padding: 7 } } },
];
Object.defineProperty(conditionsWithIterator, Symbol.iterator, {
  value: function* () { throw new Error('must not run custom iterator'); },
});
const dataRecipe = styleSlots.define({ slots: regionsWithIterator,
  variants: { state: { yes: {} } }, defaults: { state: 'yes' }, compound: conditionsWithIterator });
assert.deepEqual(Object.keys(dataRecipe()), ['root']);
assert.equal(dataRecipe().root.paddingLeft, 7);
assert.equal(dataRecipe.modifiers().root(ui.panel()).style.paddingLeft, 7);

const ordinaryConditions = [
  { when: { state: 'yes' }, style: { padding: 2 } },
  { when: { state: 'yes' }, style: { padding: 7 } },
];
Object.defineProperty(ordinaryConditions, Symbol.iterator, {
  get() { throw new Error('must not inspect custom iterator'); },
});
const ordinaryDataRecipe = ui.styleRecipe({ variants: { state: { yes: {} } },
  defaults: { state: 'yes' }, compound: ordinaryConditions });
assert.equal(ordinaryDataRecipe().paddingLeft, 7);
assert.equal(ordinaryDataRecipe.modifier()(ui.panel()).style.paddingLeft, 7);

for (const malformed of [new Array(1), Object.defineProperty([], '0', {
  get() { throw new Error('must not invoke indexed accessor'); }, enumerable: true,
}), Object.defineProperty([], '0', { value: 'root', enumerable: false })]) {
  assert.throws(() => styleSlots.define({ slots: malformed }), TypeError);
  assert.throws(() => styleSlots.define({ slots: ['root'], compound: malformed }), TypeError);
  assert.throws(() => ui.styleRecipe({ compound: malformed }), TypeError);
}
const inherited = new Array(1);
Object.setPrototypeOf(inherited, Object.assign(Object.create(Array.prototype), { 0: 'root' }));
assert.throws(() => styleSlots.define({ slots: inherited }), TypeError);
assert.throws(() => styleSlots.define({ slots: ['root'], compound: inherited }), TypeError);
assert.throws(() => ui.styleRecipe({ compound: inherited }), TypeError);
assert.throws(() => styleSlots.define({ slots: new Array(33) }), RangeError);
assert.throws(() => styleSlots.define({ slots: ['root'], compound: new Array(257) }), RangeError);

// Flattened records cannot carry a clear followed by a partial shadow into an
// already styled node. Ordered modifiers must execute both operations.
const clear = { boxShadow: false };
const partial = { shadowBlur: 9 };
const initial = ui.panel({ key: 'styled', style: { boxShadow: { color: '#ff112233', blur: 5, innerAlpha: .5 } },
  children: [ui.text('label')] });
const originalStyle = structuredClone(initial.style);
const expected = ui.modify(initial, ui.styleModifier(clear), ui.styleModifier(partial));
const resetRecipe = ui.styleRecipe({ base: clear, variants: { state: { on: partial, off: {} } }, defaults: { state: 'on' } });
for (const selection of [undefined, {}, { state: 'on' }]) {
  const modifier = resetRecipe.modifier(selection);
  assert.deepEqual(modifier(initial), expected);
  assert.deepEqual(ui.modify(initial, modifier), expected);
  assert.equal(modifier(initial).children, initial.children);
  assert.equal(modifier(initial).key, initial.key);
}
assert.notDeepEqual(ui.modify(initial, ui.styleModifier(resetRecipe())).style, expected.style);
const regions = styleSlots.define({ slots: ['root', 'label'], base: { root: clear },
  variants: { state: { on: { root: partial }, off: {} } }, defaults: { state: 'on' } });
const modifiers = regions.modifiers();
assert.ok(Object.isFrozen(modifiers));
assert.deepEqual(modifiers.root(initial), expected);
assert.equal(modifiers.label(initial), initial);
const choice = { state: 'on' }, overlay = { root: { padding: 3 } };
const captured = regions.modifiers(choice, { override: overlay });
choice.state = 'off'; overlay.root.padding = 100;
assert.equal(captured.root(initial).style.paddingLeft, 3);
assert.deepEqual(captured.root(initial).style.boxShadow, expected.style.boxShadow);
assert.deepEqual(initial.style, originalStyle);
assert.throws(() => regions.modifiers({ state: 'unknown' }), TypeError);
assert.throws(() => regions.modifiers({}, { override: { typo: {} } }), TypeError);
// Intermediate layers must not bypass existing structural guards even if the
// last layer would restore a valid final style.
const { collection } = await import(new URL('collection.js', api));
const Window = collection.virtual('ordered-slot-guard', 'x', v => v, v => ui.text(String(v)));
const window = Window({key:'win',items:[1,2],style:{width:100,height:40}});
const invalid = ui.styleRecipe({base:{gap:3}}).modifier();
assert.throws(() => invalid(window), TypeError);
assert.throws(() => ui.modify(window, invalid), TypeError);
const restored = ui.styleRecipe({base:{gap:3}}).modifier(undefined, {override:{gap:0}});
assert.throws(() => restored(window), TypeError);
