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
const { layout } = await import(new URL('layout.js', api));
const { modifierLayers } = await import(new URL('modifier-layers.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

const label = ui.text({ key: 'label' }, '120 FPS');
const padding = { name: 'inset', style: { padding: 8 } };
const background = { name: 'surface', style: { background: '#ff112233' } };
const Outside = modifierLayers.define('outside', [padding, background]);
const Inside = modifierLayers.define('inside', [background, padding]);
const out = Outside({ key: 'fps', children: label });
const inside = Inside({ key: 'fps', children: label });
assert.equal(out.style.paddingLeft, 8);
assert.equal(out.children[0].style.background, inside.style.background);
assert.equal(inside.children[0].style.paddingLeft, 8);
assert.equal(out.children[0].children[0], label);
assert.equal(inside.children[0].children[0], label);
assert.equal(out.props.interactive, false);
assert.equal(out.children[0].props.pointerEvents, 'none');
assert.equal(out.children[0].key, 'modifier-layer:surface');
const override = Outside({ key: 'fps', children: label, styles: { inset: { paddingLeft: 12 } } });
assert.equal(override.style.paddingLeft, 12);
assert.equal(override.style.paddingRight, 8);
assert.equal(override.key, out.key);
assert.equal(override.children[0].key, out.children[0].key);
assert.equal(out.style.paddingLeft, 8);
padding.style.padding = 100;
assert.equal(Outside({ key: 'fps', children: label }).style.paddingLeft, 8);

const calls = [];
const order = [layout.spacing({ padding: 3 }), node => {
  calls.push(node.style.paddingLeft);
  return ui.modify(node, ui.styleModifier({ paddingLeft: 9 }));
}];
const Same = modifierLayers.define('same', [{ name: 'box', style: { padding: 1 }, modifiers: order }]);
order.length = 0;
const same = Same({ key: 's', children: label, styles: { box: { paddingRight: 7 } },
  modifiers: [ui.styleModifier({ paddingTop: 6 })] });
assert.deepEqual(calls, [3]);
assert.equal(same.style.paddingLeft, 9);
assert.equal(same.style.paddingRight, 7);
assert.equal(same.style.paddingTop, 6);
assert.equal(same.children[0], label);

const Button = control.defineButton('button', 'toggle', { present: () => ({ children: ui.text('Toggle') }) });
const button = Button({ key: 'toggle', onClick: 'toggle', selected: true, disabled: true });
const Wrapped = modifierLayers.define('wrapped', [{ name: 'outer' }, { name: 'inner' }]);
const wrapped = Wrapped({ key: 'wrapper', children: button });
assert.equal(wrapped.children[0].children[0], button);
assert.equal(button.props.disabled, true);
assert.equal(button.props.stateValues.selected, true);
assert.equal(button.events.click, 'toggle');
assert.throws(() => ui.modify(wrapped, node => ({ ...node, props: { ...node.props, interactive: true } })), /passive shell/);
assert.throws(() => ui.modify(wrapped, node => ({ ...node, children: [label] })), /owned children/);
const Bad = modifierLayers.define('bad', [{ name: 'outer', modifiers: [node => ({ ...node, events: { click: 'escape' } })] }]);
assert.throws(() => Bad({ key: 'b', children: button }), /passive shell/);
assert.throws(() => Wrapped({ key: 'w', children: [] }), /exactly one/);
assert.throws(() => Wrapped({ key: 'w', children: ui.text('no key') }), /stable nonblank key/);
assert.throws(() => Wrapped({ key: '', children: label }), /stable nonblank key/);
assert.throws(() => Wrapped({ key: 'w', children: label, styles: { missing: {} } }), /Unknown/);
assert.throws(() => Wrapped({ key: 'w', children: label, onClick: 'unexpected' }), /Unknown modifier layer prop/);
let getter = 0;
assert.throws(() => Wrapped({ key: 'w', children: label, styles: { get inner() { getter++; return {}; } } }), /data fields/);
assert.equal(getter, 0);
assert.throws(() => modifierLayers.define('bad', [{ name: 'a' }, { name: 'a' }]), /distinct/);
assert.throws(() => modifierLayers.define('bad', Array(17).fill({ name: 'a' })), RangeError);
assert.throws(() => modifierLayers.define('bad', [{ name: 'a', modifiers: Array(129).fill(node => node) }]), RangeError);
assert.throws(() => modifierLayers.define('bad', [{ name: 'a', modifiers: Array(1) }]), /data fields/);
const tracked = renderTracked(ctx => Outside({ key: 'fps', children: label, styles: ctx.props.styles }),
  { props: { styles: { inset: { padding: 14 } } } });
assert.equal(tracked.tree.style.paddingLeft, 14);
assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' && path.join('.') === 'props.styles.inset.padding'));
