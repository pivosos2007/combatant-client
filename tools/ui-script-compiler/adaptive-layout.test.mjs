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
const { control } = await import(new URL('control.js', api));
const { adaptiveLayout } = await import(new URL('adaptive-layout.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

const names = ['header', 'body', 'actions'];
const narrow = { flow: { direction: 'column', gap: 4 } };
const wide = { grid: { matrix: [['body', 'header'], ['body', 'actions']], profile: { columns: ['1fr', 100], gap: 8 } } };
const rules = [
  { minWidth: 480, minHeight: 100, layout: wide },
  { minWidth: 320, layout: { flow: { direction: 'row', gap: 6 } } },
];
const Adaptive = adaptiveLayout.define('fixture', names, narrow, rules);
// Definition and all native modifiers are detached from mutable declaration records.
names.reverse(); narrow.flow.direction = 'row'; wide.grid.matrix[0][0] = 'actions'; rules.length = 0;
const Action = control.defineButton('fixture:action', 'toggle', { present: () => ({ children: ui.text('Go') }) });
const header = ui.panel({ key: 'header', style: { position: 'absolute', gridRow: 8, rowSpan: 2 } });
const body = ui.column({ key: 'body', children: [ui.text({ key: 'text' }, 'Text')] });
const actions = Action({ key: 'action', selected: true, onClick: 'activate' });
const items = { actions, body, header };
const props = { key: 'layout', items, availableWidth: 100, availableHeight: 100 };
const small = Adaptive(props);
const medium = Adaptive({ ...props, availableWidth: 480, availableHeight: 99 });
const large = Adaptive({ ...props, availableWidth: 480 - 1e-8 });
const again = Adaptive(props);
for (const node of [small, medium, large, again]) {
  assert.equal(node.type, 'panel');
  assert.equal(node.key, small.key);
  assert.equal(node.children.length, 3);
  assert.deepEqual(node.children.map(child => child.key), [header.key, body.key, actions.key]);
  assert.deepEqual(node.children.map(child => child.type), [header.type, body.type, actions.type]);
  assert.equal(node.children[2].events.click, 'activate');
  assert.equal(node.children[2].props.stateValues.selected, true);
  assert.equal(node.children[1].children, body.children);
  assert.equal(node.props.interactive, false);
  assert.equal(node.props.pointerEvents, 'none');
  for (const child of node.children) assert.equal(child.style.position, 'relative');
}
assert.equal(small.style.flexDirection, 'column');
assert.equal(medium.style.flexDirection, 'row');
for (const node of [small, medium, again]) {
  assert.equal(node.style.gridTemplateColumns, 'none');
  assert.equal(node.style.gridTemplateRows, 'none');
  for (const child of node.children) {
    assert.equal(child.style.gridRow, 'auto');
    assert.equal(child.style.gridColumn, 'auto');
    assert.equal(child.style.rowSpan, 1);
    assert.equal(child.style.columnSpan, 1);
  }
}
assert.equal(large.style.gridTemplateColumns, '1fr 100');
assert.equal(large.style.gridTemplateRows, 'auto auto');
assert.deepEqual(large.children.map(n => [n.style.gridRow, n.style.gridColumn, n.style.rowSpan, n.style.columnSpan]),
  [[0, 1, 1, 1], [0, 0, 2, 1], [1, 1, 1, 1]]);
assert.equal(header.style.position, 'absolute');
assert.equal(header.style.gridRow, 8);
assert.equal(header.style.rowSpan, 2);
assert.deepEqual(small, again);

// Structural ownership remains protected through the normal modifier pipeline.
const painted = ui.modify(large, ui.styleModifier({ background: '#ff112233', padding: 3 }));
assert.equal(painted.style.paddingLeft, 3);
assert.equal(painted.children, large.children);
assert.throws(() => ui.modify(large, ui.styleModifier({ gridTemplateColumns: 'none' })), /owns gridTemplateColumns/);
assert.throws(() => ui.modify(small, ui.styleModifier({ flexDirection: 'row' })), /owns flexDirection/);
assert.throws(() => Adaptive({ ...props, modifiers: [n => ({ ...n, children: n.children.slice().reverse() })] }), /owned children/);
assert.throws(() => Adaptive({ ...props, modifiers: [n => {
  n.children[0].style.gridColumn = 7; return n;
}] }), /owns gridColumn/);
assert.throws(() => ui.modify(large.children[2], n => ({ ...n, events: { ...n.events, click: 'other' } })), /action references/);

const make = (strategy, alternatives = []) => adaptiveLayout.define('invalid', ['header', 'body'], strategy, alternatives);
const fallback = { flow: { direction: 'column' } };
for (const bad of [{}, { flow: {}, grid: {} }, { grid: { matrix: [['header']] } },
  { grid: { matrix: [['header', 'body', 'extra']] } }, { flow: { direction: 'diagonal' } }]) {
  assert.throws(() => make(bad));
}
assert.throws(() => make(fallback, [{ layout: fallback }]), TypeError);
assert.throws(() => make(fallback, [{ minWidth: 100, maxWidth: 100 + 1e-8, layout: fallback }]), RangeError);
assert.throws(() => adaptiveLayout.define('bad', ['x', 'x'], fallback), TypeError);
assert.throws(() => adaptiveLayout.define('bad', new Array(1), fallback), TypeError);
assert.throws(() => adaptiveLayout.define('bad', Array(257).fill('x'), fallback), RangeError);
assert.throws(() => make(fallback, Array(257).fill({ minWidth: 1, layout: fallback })), RangeError);
assert.throws(() => Adaptive({ ...props, key: '' }), TypeError);
assert.throws(() => Adaptive({ ...props, availableHeight: -Number.MIN_VALUE }), TypeError);
assert.throws(() => Adaptive({ ...props, items: { header, body } }), TypeError);
assert.throws(() => Adaptive({ ...props, items: { ...items, extra: body } }), TypeError);
assert.throws(() => Adaptive({ ...props, items: { ...items, body: header } }), TypeError);
assert.throws(() => Adaptive({ ...props, items: { ...items, body: ui.panel() } }), TypeError);
assert.throws(() => Adaptive({ ...props, children: ui.text('unowned') }), TypeError);
let getter = 0;
assert.throws(() => Adaptive({ ...props, items: { ...items, get body() { getter++; return body; } } }), TypeError);
assert.throws(() => make({ get flow() { getter++; return fallback.flow; } }), TypeError);
assert.equal(getter, 0);
const tracked = renderTracked(ctx => Adaptive({ ...props, availableWidth: ctx.props.width, availableHeight: ctx.props.height }),
  { props: { width: 480, height: 100 } });
assert.equal(tracked.tree.style.gridTemplateColumns, '1fr 100');
for (const field of ['width', 'height']) {
  assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' && path.join('.') === `props.${field}`));
}
