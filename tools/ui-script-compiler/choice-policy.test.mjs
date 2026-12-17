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
const { choice } = await import(new URL('choice.js', api));
const { select, comboBox } = await import(new URL('select.js', api));
const { navigation } = await import(new URL('navigation.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

const item = Object.freeze({ id: 'a', onClick: 'activate-a', onSecondaryClick: 'secondary-a',
  onAuxiliaryClick: 'auxiliary-a' });
const locked = Object.freeze({ ...item, readOnly: true });
const disabled = Object.freeze({ id: 'b', onClick: 'activate-b', disabled: true });
const enabled = Object.freeze({ id: 'c', onClick: 'activate-c' });
const items = Object.freeze([locked, disabled, enabled]);
const seen = [];
const present = props => {
  seen.push([props.item.id, props.disabled, props.readOnly, props.selected]);
  return { children: ui.text(props.item.id) };
};
const Eager = choice.define('choice-policy-eager', 'single', { present });
const Multi = choice.define('choice-policy-multi', 'multiple', { present });
const Virtual = choice.virtual('choice-policy-window', 'single', { present });
const virtualButtons = node => node.children.map(row => row.children[0]);
function check(button, blocked, selected, source) {
  assert.equal(button.type, 'button');
  assert.equal(button.props.interactive, true);
  assert.equal(button.props.disabled, blocked);
  assert.equal(button.props.stateValues.disabled, blocked);
  assert.equal(button.props.stateValues.selected, selected);
  assert.equal(button.events.click, source.onClick);
  assert.equal(button.events.secondaryClick, source.onSecondaryClick);
  assert.equal(button.events.auxiliaryClick, source.onAuxiliaryClick);
}
function verifyGroup(buttons, groupLocked = false) {
  check(buttons[0], true, true, locked);
  check(buttons[1], true, false, disabled);
  check(buttons[2], groupLocked, false, enabled);
}
const invoke = (Factory, extra = {}) => Factory({ key: 'root', items, selected: 'a', ...extra });
const eager = invoke(Eager);
verifyGroup(eager.children);
assert.deepEqual(seen.splice(0), [['a',true,true,true],['b',true,false,false],['c',false,false,false]]);
const groupLocked = invoke(Eager, { readOnly: true });
verifyGroup(groupLocked.children, true);
assert.deepEqual(seen.splice(0), [['a',true,true,true],['b',true,true,false],['c',true,true,false]]);
verifyGroup(invoke(Eager, { disabled: true }).children, true);
assert.deepEqual(seen.splice(0), [['a',true,true,true],['b',true,false,false],['c',true,false,false]]);
const unblocked = invoke(Eager, { items: [item, disabled, enabled] });
check(unblocked.children[0], false, true, item);
assert.equal(unblocked.children[0].key, eager.children[0].key);
const multi = invoke(Multi, { selected: ['a', 'c'] });
check(multi.children[0], true, true, locked);
check(multi.children[2], false, true, enabled);
const virtual = invoke(Virtual);
verifyGroup(virtualButtons(virtual));
assert.equal(virtualButtons(invoke(Virtual, { items: [item, disabled, enabled] }))[0].key, virtualButtons(virtual)[0].key);
verifyGroup(virtualButtons(invoke(Virtual, { readOnly: true })), true);
// An absent/off-window selected key is not rewritten to a visible enabled choice.
assert.ok(virtualButtons(invoke(Virtual, { selected: 'outside' })).every(b => b.props.stateValues.selected === false));
for (const value of [null, 1, 'true', {}]) {
  for (const Factory of [Eager, Virtual]) {
    assert.throws(() => invoke(Factory, { readOnly: true, items: [{ ...item, readOnly: value }] }), /Option readOnly/);
    assert.throws(() => invoke(Factory, { disabled: true, items: [{ ...item, disabled: value }] }), /Option disabled/);
  }
}
// Do not fabricate an action when an option is locked; the same lexical contract applies.
assert.throws(() => invoke(Eager, { items: [{ id: 'a', readOnly: true }] }), /registered action/);
const forge = node => ({ ...node, props: { ...node.props, disabled: false } });
assert.throws(() => ui.modify(eager.children[0], forge), /activation and controlled state/);
assert.throws(() => ui.modify(virtualButtons(virtual)[0], forge), /activation and controlled state/);
// Read-side policy changes are tracked and do not mutate the host snapshot.
const tracked = renderTracked(ctx => invoke(Eager, { items: ctx.props.items }), {
  props: { items: [{ ...locked }, { ...enabled }] }
});
assert.ok(tracked.dependencies.some(([kind, path]) => kind === 'value' && path.join('.') === 'props.items.0.readOnly'));
check(tracked.tree.children[0], true, true, locked);
assert.equal(locked.readOnly, true);

const view = { presentTrigger: () => ({}), presentOption: present };
const Select = select.define('choice-policy-select', view);
const Combo = comboBox.define('choice-policy-combo', { ...view, presentQuery: () => ({}) });
const base = { key: 'select', items, selected: 'a', open: true, onToggle: 'toggle' };
verifyGroup(Select(base).children[1].children);
verifyGroup(Combo({ ...base, selectedText: 'a', query: '', onFocus: 'focus' }).children[1].children);
const anchored = select.defineAnchored('choice-policy-anchored', view);
verifyGroup(anchored.Surface({ key: 'surface', items, selected: 'a' }).children);
const anchoredVirtual = comboBox.defineAnchored('choice-policy-virtual-combo', {
  ...view, virtualId: 'choice-policy-combo-window', presentQuery: () => ({})
});
verifyGroup(virtualButtons(anchoredVirtual.Surface({ key: 'surface', items, selected: 'a' })));
const Tabs = navigation.defineTabs('choice-policy-tabs', {
  presentTab: present, presentPanel: value => ui.panel({ children: ui.text(value.id) })
});
const tabs = Tabs({ key: 'tabs', items, selected: 'a' });
verifyGroup(tabs.children[0].children);
assert.equal(tabs.children.length, 2); // A blocked selected tab retains its authoritative content.
console.log('choice policy fixtures');
