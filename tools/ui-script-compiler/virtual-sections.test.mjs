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
const { collection } = await import(new URL('collection.js', api));
const { virtualSections } = await import(new URL('virtual-sections.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));
const id = 'mixed-sections';
const row = (key, section, kind, label) => ({ key, section, kind, data: { label } });
const heading = row('header:1', 'one', 'heading', 'Graphics');
const entry = row(1, 'one', 'item', 'Bloom');
const footer = row('1', 'one', 'footer', 'End');
const ordinary = row(1n, 'two', 'static', 'Information');
const visited = [];
const present = (r, ctx) => {
  assert(Object.isFrozen(r));
  visited.push([r.key, r.section, r.kind, ctx.prefix]);
  return ui.text({ key: 'label' }, ctx.prefix + r.data.label);
};
const renderers = { heading: present, item: present, footer: present, static: present };
const Window = virtualSections.define(id, 'y', renderers);
renderers.item = () => assert.fail('Renderer declaration was not captured');
const context = { prefix: '>' };
const props = items => ({ key: 'owner', items, context, style: { width: 120, height: 100 } });
const keys = items => items.map(r => collection.virtualKey(id, r.key));
const root = Window(props([heading, entry, footer, ordinary]));
assert.equal(root.type, 'scroll');
assert.equal(root.style.overflow, 'scroll-y');
assert.equal(root.style.gap, 0);
assert.deepEqual(root.children.map(n => n.key), keys([heading, entry, footer, ordinary]));
assert.deepEqual(visited.splice(0), [heading, entry, footer, ordinary].map(r => [r.key, r.section, r.kind, '>']));
assert.equal(root.children[1].children[0].props.text, '>Bloom');
const partial = Window(props([entry, footer])); // no heading in the window
assert.equal(partial.key, root.key);
assert.equal(partial.children[0].key, root.children[1].key);
assert.equal(partial.children[0].children[0].key, root.children[1].children[0].key);
assert.equal(Window(props([])).key, root.key);
assert.equal(Window(props([])).children.length, 0);
const direct = collection.virtual(id, 'y', r => r.key, () => ui.text('direct'));
assert.equal(direct(props([entry])).key, root.key);
assert.equal(direct(props([entry])).children[0].key, partial.children[0].key);
const horizontal = virtualSections.define('mixed-x', 'x', { item: present });
assert.equal(horizontal(props([entry])).style.overflow, 'scroll-x');
visited.length = 0;
// Reject invalid later rows before the first template can run.
for (const invalid of [[entry, { ...footer, kind: 'unknown' }], [entry, { ...footer, key: 1 }],
  [entry, { ...footer, section: '' }], [entry, { ...footer, data: undefined, extra: true }],
  [entry, { key: 'missing', section: 'one', kind: 'item' }], [entry, , footer], new Array(8193)]) {
  assert.throws(() => Window(props(invalid)));
  assert.equal(visited.length, 0);
}
let getter = 0;
const accessor = { ...footer, get kind() { getter++; return 'footer'; } };
assert.throws(() => Window(props([entry, accessor])), TypeError);
assert.equal(getter, 0);
assert.equal(visited.length, 0);
const getterWindow = [entry];
Object.defineProperty(getterWindow, '1', { enumerable: true, get() { getter++; return footer; } });
assert.throws(() => Window(props(getterWindow)), TypeError);
assert.equal(getter, 0);
assert.throws(() => virtualSections.define(id, 'y', { get heading() { getter++; return present; } }), TypeError);
assert.equal(getter, 0);
assert.throws(() => virtualSections.define(id, 'y', {}), RangeError);
assert.throws(() => virtualSections.define(id, 'y', { item: 1 }), TypeError);
assert.throws(() => Window({ ...props([entry]), source: [] }), TypeError);
assert.throws(() => ui.modify(root, n => ({ ...n, children: n.children.slice(1) })), TypeError);
assert.throws(() => ui.modify(root, ui.styleModifier({ gap: 2 })), TypeError);
const tracked = renderTracked(ctx => Window(props(ctx.props.rows)), { props: { rows: [entry] } });
for (const field of ['key', 'section', 'kind', 'data.label']) {
  assert.ok(tracked.dependencies.some(([kind, segments]) => kind === 'value' &&
    segments.join('.') === 'props.rows.0.' + field));
}
