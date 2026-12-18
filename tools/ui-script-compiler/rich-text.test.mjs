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
const { richText } = await import(new URL('rich-text.js', api));
const { paint } = await import(new URL('paint.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

// Differently spelled colors and independently allocated formats coalesce without
// touching source content. UTF-16 offsets also cover surrogate pairs and combining marks.
const defaults = { fontRole: 'body', fontSize: 12, fontWeight: 500, color: '#123456' };
const spans = ['a😀', { text: 'e\u0301', style: { color: '#ff123456' } }, { text: '', style: { fontWeight: 800 } }, '\n世界'];
const doc = richText.compose(spans, defaults);
assert.equal(doc.text, 'a😀e\u0301\n世界');
assert.deepEqual(doc.runs, [{ start: 0, end: doc.text.length, style: { ...defaults, color: '#FF123456' } }]);
assert(Object.isFrozen(doc) && Object.isFrozen(doc.runs) && Object.isFrozen(doc.runs[0]) &&
  Object.isFrozen(doc.runs[0].style) && Object.isFrozen(doc.defaults));
defaults.fontWeight = 100;
spans[1].text = 'changed';
assert.equal(doc.runs[0].style.fontWeight, 500);
assert.equal(doc.text, 'a😀e\u0301\n世界');

const paragraph = { width: 140, fontSize: 20, whiteSpace: 'pre-wrap', overflowWrap: 'anywhere',
  lineHeight: 16, maxLines: 2, textOverflow: 'ellipsis', textAlign: 'center' };
const actual = richText.node(doc, { key: 'label', class: 'body', style: paragraph });
const expected = ui.text({ key: 'label', class: 'body', style: ui.style(paragraph, doc.runs[0].style) }, doc.text);
assert.deepEqual(actual, expected);
assert.equal(actual.type, 'text');
assert.equal(actual.style.fontSize, 12);
assert.equal(actual.props.text, doc.text);
assert.deepEqual(actual.children, []);

const mixed = richText.compose(['A', { text: '😀', style: { fontStyle: 'italic' } }, 'B'], { fontWeight: 400 });
assert.deepEqual(mixed.runs.map(r => [r.start, r.end]), [[0, 1], [1, 3], [3, 4]]);
assert.equal(mixed.runs[1].style.fontWeight, 400);
assert.equal(mixed.runs[1].style.fontStyle, 'italic');
assert.equal(mixed.text, 'A😀B'); // explicit unformatted source projection
assert.throws(() => richText.node(mixed), /native attributed text layout/);
assert.throws(() => richText.node({ ...doc }), TypeError); // not a composed value
const empty = richText.compose(['', { text: '' }], { fontSize: 16 });
assert.equal(empty.text, '');
assert.deepEqual(empty.runs, []);
assert.equal(richText.node(empty).style.fontSize, 16);
assert.equal(richText.node(empty).props.text, '');

const base = richText.compose(['whole ', 'text']);
const gradient = paint.linear('#112233', '#445566', 45);
const painted = richText.node(base, { paint: gradient });
assert.deepEqual(painted.props, { text: 'whole text', ...paint.text(gradient) });
assert.deepEqual(painted.children, []);
assert.throws(() => richText.node(doc, { paint: gradient }), /conflicts/);
assert.throws(() => richText.node(base, { style: { color: '#FFFFFF' }, paint: gradient }), /conflicts/);
assert.throws(() => richText.node(base, { paint: paint.linear('#112233', '#445566', 45, 1) }), /offset/);
assert.throws(() => richText.node(base, { style: { letterSpacing: 1 } }), /Unknown paragraph style/);
assert.throws(() => richText.node(base, { children: [] }), TypeError);

for (const invalid of [{ text: 1 }, { text: 'x', style: { fontWeight: 0 } },
  { text: 'x', style: { fontWeight: 700.5 } }, { text: 'x', style: { fontRole: 'unknown' } },
  { text: 'x', style: { fontSize: Number.MIN_VALUE } }, { text: 'x', style: { fontSize: Infinity } },
  { text: 'x', style: { fontFamily: ' ' } }, { text: 'x', style: { color: '#123' } },
  { text: 'x', style: { color: null } }, { text: 'x', style: { fontStyle: 'bold' } },
  { text: 'x', style: { letterSpacing: 1 } }, { text: 'x', widget: ui.panel() },
  { text: 'x', style: { underline: true } }]) {
  assert.throws(() => richText.compose([invalid]));
}
assert.throws(() => richText.compose(new Array(2)), TypeError);
assert.throws(() => richText.compose(new Array(4097)), RangeError);
assert.throws(() => richText.compose(['x'.repeat((1 << 20) + 1)]), RangeError);
let getterCalls = 0;
const getter = { get text() { getterCalls++; return 'secret'; } };
assert.throws(() => richText.compose([getter]), TypeError);
assert.equal(getterCalls, 0);
const accessorArray = [];
Object.defineProperty(accessorArray, '0', { enumerable: true, get() { getterCalls++; return 'secret'; } });
assert.throws(() => richText.compose(accessorArray), TypeError);
assert.equal(getterCalls, 0);

const tracked = renderTracked(ctx => richText.node(richText.compose(ctx.props.spans, ctx.props.defaults)), {
  props: { spans: [{ text: 'tracked', style: { fontWeight: 600 } }], defaults: { fontSize: 12 } }
});
assert.equal(tracked.tree.props.text, 'tracked');
for (const path of ['props.spans.0.text', 'props.spans.0.style.fontWeight', 'props.defaults.fontSize']) {
  assert.ok(tracked.dependencies.some(([kind, segments]) => kind === 'value' && segments.join('.') === path));
}
