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
const { environment: env } = await import(new URL('environment.js', api));
const { styleSlots } = await import(new URL('style-slots.js', api));
const { styleTemplate } = await import(new URL('style-template.js', api));
const { control } = await import(new URL('control.js', api));

const slots = ['root', 'label'];
const base = { root: { padding: 2, background: '#ff112233' }, label: { fontSize: 10 } };
const variants = {
  density: { compact: { root: { padding: 4 } }, normal: {} },
  tone: { normal: {}, warning: { root: { paddingLeft: 9 }, label: { color: '#ffffaa00' } } },
};
const defaults = { density: 'compact', tone: 'normal' };
const compound = [{ when: { density: 'compact', tone: 'warning' }, slots: { root: { paddingRight: 12 } } }];
const definition = { slots, base, variants, defaults, compound };
const fallback = styleSlots.define(definition);
const card = styleTemplate.define('card', definition);
const sibling = styleTemplate.define('card', definition);
const first = card.forScope(env.root);
assert.ok(Object.isFrozen(card));
assert.ok(Object.isFrozen(first));
assert.equal(card.forScope(env.root), first);
assert.deepEqual(first({ tone: 'warning' }), fallback({ tone: 'warning' }));
assert.notEqual(sibling.forScope(env.root), first);
// The fallback captures the cold declarations, not mutable input references.
slots[0] = 'other'; variants.density.compact.root.padding = 100;
assert.equal(first().root.paddingLeft, 4);
assert.deepEqual(Object.keys(first()), ['root', 'label']);

// Replacement uses the original axis precedence, despite reversed declaration order.
const replacement = {
  base: { root: { padding: 1, boxShadow: false }, label: { fontSize: 14 } },
  variants: {
    tone: { warning: { root: { paddingLeft: 19, shadowBlur: 9 } }, normal: {} },
    density: { normal: {}, compact: { root: { padding: 6 } } },
  },
  defaults: { density: 'compact', tone: 'warning' },
  compound: [{ when: { density: 'compact', tone: 'warning' }, slots: { root: { paddingRight: 17 } } }],
};
const binding = card.bind(replacement);
const scope = env.derive(env.root, binding);
const active = card.forScope(scope);
const expected = styleSlots.define({ ...replacement, slots: ['root', 'label'], variants: {
  density: replacement.variants.density, tone: replacement.variants.tone,
} });
assert.equal(active, card.forScope(env.derive(scope, env.bind(env.keys.locale, 'lv'))));
assert.equal(env.derive(scope, binding), scope);
assert.equal(sibling.forScope(scope), sibling.forScope(env.root));
assert.equal(card.forScope(env.derive(scope, card.reset())), first);
assert.equal(card.forScope(scope), active);
assert.equal(card.forScope(env.root), first);
assert.equal(env.provide(scope, [card.reset()], child => card.forScope(child)), first);
assert.equal(card.forScope(scope), active);
assert.equal(active().root.paddingLeft, 19);
assert.equal(active().root.paddingRight, 17);
assert.deepEqual(active(), expected());
assert.equal(active(undefined, { override: { root: { padding: 3 } } }).root.paddingLeft, 3);
assert.deepEqual(active(undefined, { theme: { root: { padding: 44 } }, override: { label: { fontSize: 12 } } }),
  expected(undefined, { theme: { root: { padding: 44 } }, override: { label: { fontSize: 12 } } }));
replacement.variants.tone.warning.root.paddingLeft = 99;
assert.equal(active().root.paddingLeft, 19);

// Ordered modifiers retain reset semantics and existing control guards.
const Button = control.defineButton('fixture:button', 'toggle', { present: () => ({}) });
const button = Button({ key: 'mode', onClick: 'action:mode', selected: true, disabled: true });
const prior = ui.modify(button, ui.styleModifier({ boxShadow: { color: '#ff123456', blur: 4, innerAlpha: .5 } }));
const node = ui.modify(prior, active.modifiers().root);
assert.deepEqual(node, ui.modify(prior, expected.modifiers().root));
assert.equal(node.key, button.key);
assert.equal(node.type, button.type);
assert.equal(node.props, button.props);
assert.equal(node.events, button.events);
assert.equal(node.children, button.children);
assert.throws(() => ui.modify(node, current => ({ ...current, props: { ...current.props, disabled: false } })), /preserve/);

// Full replacement is not an implicit merge with fallback. Missing options and unknown slots reject.
const empty = card.bind({ variants: { density: { compact: {}, normal: {} }, tone: { normal: {}, warning: {} } } });
assert.deepEqual(card.forScope(env.derive(scope, empty))().root, {});
const invalid = [
  {}, { variants: { density: { compact: {}, normal: {} } } },
  { variants: { density: { compact: {} }, tone: { normal: {}, warning: {} } } },
  { variants: { density: { compact: {}, normal: {} }, tone: { normal: {}, warning: {}, extra: {} } } },
  { ...replacement, slots: ['root', 'label'] },
  { ...replacement, base: { nonexistent: {} } },
  { ...replacement, defaults: { tone: 'extra' } },
  { ...replacement, compound: [{ when: { tone: 'warning' }, slots: { label: { nonexistent: 1 } } }] },
];
for (const value of invalid) assert.throws(() => card.bind(value), TypeError);
assert.throws(() => card.forScope({}), TypeError);
assert.throws(() => styleTemplate.define(' ', definition), TypeError);
let invoked = 0;
assert.throws(() => card.bind({ get variants() { invoked++; return replacement.variants; } }), TypeError);
assert.equal(invoked, 0);
const getterSlots = Object.defineProperty(['root'], '0', { get() { invoked++; return 'root'; } });
assert.throws(() => styleTemplate.define('getter', { slots: getterSlots }), TypeError);
assert.equal(invoked, 0);
const noVariants = styleTemplate.define('plain', { slots: ['root'], base: { root: { padding: 1 } } });
assert.equal(noVariants.forScope(env.derive(env.root, noVariants.bind({ base: { root: { padding: 9 } } })))().root.paddingLeft, 9);
assert.throws(() => noVariants.bind({ variants: { arbitrary: { one: {} } } }), TypeError);
// Failed bindings do not affect any already compiled resource or scope.
assert.equal(card.forScope(scope), active);
assert.equal(active().root.paddingLeft, 19);
console.log('Scoped style template authoring fixtures');
