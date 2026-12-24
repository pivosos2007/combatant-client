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
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('ui.js', api));

let checks = 0;
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const deep = (actual, expected, message) => { assert.deepEqual(actual, expected, message); checks++; };
const bad = (fn, message) => { assert.throws(fn, TypeError, message); checks++; };

let seen;
const Card = ui.component('NormalizedProps', {}, (props, scope) => {
  seen = {
    sameChildren: props.children === scope.children,
    sameSlots: props.slots === scope.slots,
    childrenFrozen: Object.isFrozen(props.children),
    slotsFrozen: Object.isFrozen(props.slots),
    labelChildren: props.children?.map(node => node.type + ':' + (node.props.text ?? '')),
    labelSlot: props.slots?.label?.map(node => node.type + ':' + (node.props.text ?? '')),
    key: props.key,
  };
  return ui.column({ key: scope.key, children: [...props.children, ...(props.slots.label ?? [])] });
});

const rendered = Card({
  key: 'card', slots: { label: [ui.text('slot'), 'text'], trailing: 's' }, children: ['child', ui.text('node')],
});
eq(seen.key, 'card');
eq(seen.sameChildren, true);
eq(seen.sameSlots, true);
eq(seen.childrenFrozen, true);
eq(seen.slotsFrozen, true);
deep(seen.labelChildren, ['text:child', 'text:node']);
deep(seen.labelSlot, ['text:slot', 'text:text']);
deep(rendered.children.map(node => node.props.text), ['child', 'node', 'slot', 'text']);
eq(Object.isFrozen(rendered.children), false);
eq(rendered.key, '@component:15:NormalizedProps:4:card:');

// JSX supplies children through the same normalized prop path and scope.
const jsx = ui.h(Card, { key: 'jsx', slots: { label: ui.text('jsx-slot') } }, 'jsx-child');
eq(seen.key, 'jsx');
eq(seen.sameChildren, true);
eq(seen.sameSlots, true);
eq(seen.childrenFrozen, true);
eq(seen.slotsFrozen, true);
deep(seen.labelChildren, ['text:jsx-child']);
deep(seen.labelSlot, ['text:jsx-slot']);
deep(jsx.children.map(node => node.props.text), ['jsx-child', 'jsx-slot']);

// Components invoked without content do not acquire absent props keys or mutate inputs.
let absentSeen;
const Bare = ui.component('BareProps', {}, (props, scope) => {
  absentSeen = {
    hasChildren: Object.hasOwn(props, 'children'), hasSlots: Object.hasOwn(props, 'slots'),
    sameChildren: props.children === undefined && scope.children.length === 0,
    sameSlots: props.slots === undefined && Object.keys(scope.slots).length === 0,
  };
  return ui.panel({ key: scope.key });
});
const input = { key: 'bare', style: { width: 10 } };
Bare(input);
deep(absentSeen, { hasChildren: false, hasSlots: false, sameChildren: true, sameSlots: true });
deep(input, { key: 'bare', style: { width: 10 } });
// Null explicit content is normalized to the same empty immutable values without
// retaining a mutable null in component props.
let nullSeen;
const Nullable = ui.component('NullableProps', {}, (props, scope) => {
  nullSeen = { children: props.children, slots: props.slots, same: props.children === scope.children && props.slots === scope.slots };
  return ui.panel({ key: scope.key });
});
Nullable({ key: 'null', children: null, slots: null });
eq(nullSeen.same, true);
eq(Object.isFrozen(nullSeen.children), true);
eq(nullSeen.children.length, 0);
eq(Object.isFrozen(nullSeen.slots), true);
eq(Object.keys(nullSeen.slots).length, 0);

// A component that forwards props to another component preserves normalized content.
let forwarded;
const Child = ui.component('ForwardedChild', {}, (props, scope) => {
  forwarded = props.children;
  return ui.row({ key: scope.key, children: props.children });
});
const Parent = ui.component('ForwardingParent', {}, (props, scope) => Child({ ...props, key: 'nested' }));
const forwardedRoot = Parent({ key: 'parent', children: ['a', ui.text('b')] });
eq(forwardedRoot.children.length, 2);
eq(forwardedRoot.children.map(node => node.props.text).join(':'), 'a:b');
eq(Array.isArray(forwarded), true);
eq(Object.isFrozen(forwarded), true);
eq(forwarded.length, 2);
eq(forwarded[0].props.text, 'a');
eq(forwarded[1].props.text, 'b');

// Invalid content still rejects before presentation with a stable diagnostic.
let calls = 0;
const Invalid = ui.component('InvalidContent', {}, (_props, scope) => { calls++; return ui.panel({ key: scope.key }); });
bad(() => Invalid({ key: 'invalid', slots: [] }));
bad(() => Invalid({ key: 'invalid', children: () => () => {} }));
eq(calls, 0);

console.log(`Component prop normalization: ${checks} assertions`);
