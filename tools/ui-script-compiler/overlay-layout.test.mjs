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
const { overlayLayout } = await import(new URL('overlay-layout.js', api));

const declaration = [
  { name: 'background', horizontal: 'stretch' },
  'content',
  { name: 'badge', horizontal: 'end', vertical: 'start', insets: { right: 3, top: 2 } },
  { name: 'center', horizontal: 'center', vertical: 'center' },
];
const Surface = overlayLayout.define('fixture:overlay', declaration);
declaration[2].insets.right = 99;
declaration.reverse();
const Button = control.defineButton('fixture:button', 'toggle', { present: () => ({ children: ui.text('Toggle') }) });
const items = {
  content: Button({ key: 'main', selected: true, onClick: 'toggle' }),
  background: ui.panel({ key: 'bg', style: { width: 'fill', height: 'fill', background: '#ff112233' } }),
  badge: ui.text({ key: 'badge-text' }, '120'),
  center: null,
};
const first = Surface({ key: 'status', items, style: { padding: 4, width: 120 } });
assert.equal(first.type, 'stack');
assert.equal(first.props.interactive, false);
assert.equal(first.props.pointerEvents, 'none');
assert.equal(first.children.length, 4);
const [bg, main, badge, center] = first.children;
assert.equal(main.key, items.content.key);
assert.equal(main.props.stateValues.selected, true);
assert.equal(main.events.click, 'toggle');
assert.equal(main.style.position, 'relative');
assert.equal(bg.children[0].key, items.background.key);
assert.equal(bg.style.alignItems, 'stretch');
assert.equal(badge.style.position, 'absolute');
assert.equal(badge.style.right, 3);
assert.equal(badge.style.top, 2);
assert.equal(badge.style.left, 0);
assert.equal(badge.style.bottom, 0);
assert.equal(badge.style.alignItems, 'end');
assert.equal(center.style.alignItems, 'center');
assert.equal(center.style.justifyContent, 'center');
assert.equal(center.children.length, 0);
assert(Object.isFrozen(badge.style));
for (const shell of [bg, badge, center]) {
  assert.equal(shell.type, 'stack');
  assert.equal(shell.props.interactive, false);
  assert.equal(shell.props.pointerEvents, 'none');
}
const second = Surface({ key: 'status', items: { ...items, center: ui.text({ key: 'center-text' }, 'Ready') }, style: { width: 200 } });
assert.equal(second.key, first.key);
assert.deepEqual(second.children.map(child => child.key), first.children.map(child => child.key));
assert.equal(second.children[3].children.length, 1);
assert.equal(first.children[3].children.length, 0);
assert.equal(ui.modify(first, ui.styleModifier({ width: 240 })).style.width, 240);
assert.throws(() => ui.modify(first, ui.styleModifier({ display: 'flex' })), /stack layout/);
assert.throws(() => ui.modify(first, ui.styleModifier({ gridTemplateColumns: '1fr' })), /stack layout/);
assert.throws(() => ui.modify(first, node => ({ ...node, children: [...node.children].reverse() })), /owned children/);
assert.throws(() => ui.modify(first, node => ({ ...node, props: { ...node.props, interactive: true } })), /passive shell/);
assert.throws(() => Surface({ key: 'status', items, style: { overflow: 'scroll-y' } }), /stack layout/);
assert.throws(() => Surface({ key: 'status', items: { ...items, center: undefined } }), /stable key/);
assert.throws(() => Surface({ key: 'status', items: { ...items, extra: null } }), /Invalid overlay items field/);
assert.throws(() => Surface({ key: 'status', items: { content: items.content } }), /every named item/);
assert.throws(() => Surface({ key: 'status', items: { ...items, content: null } }), /stable key/);
assert.throws(() => Surface({ key: 'status', items: { ...items, content: ui.panel({ key: 'abs', style: { position: 'absolute' } }) } }), /participate in flow/);
let getter = false;
assert.throws(() => Surface({ key: 'status', items: { ...items, get badge() { getter = true; return null; } } }), /Invalid overlay items field/);
assert.equal(getter, false);
for (const invalid of [[], ['content', 'content'], [{ name: 'x' }], ['content', { name: 'content' }], ['content', { name: 'x', vertical: 'stretch' }], ['content', { name: 'x', insets: { top: -1 } }], ['content', { name: 'x', insets: { top: Infinity } }]]) {
  assert.throws(() => overlayLayout.define('invalid', invalid));
}
assert.throws(() => overlayLayout.define('invalid', ['content', , { name: 'x' }]), /dense data/);
