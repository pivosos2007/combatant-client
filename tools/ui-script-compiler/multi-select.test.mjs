/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import assert from 'node:assert/strict';
import { test } from 'node:test';
import { readFile } from 'node:fs/promises';
const api = new URL('../../src/main/resources/assets/combatant/ui/api/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(await readFile(new URL('ui.contract.json', api), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { select, comboBox } = await import(new URL('select.js', api));
const { ui } = await import(new URL('ui.js', api));

const items = Object.freeze([
  Object.freeze({id: 'a', onClick: 'chooseA'}),
  Object.freeze({id: 'b', onClick: 'chooseB', disabled: true}),
  Object.freeze({id: 9007199254740993n, onClick: 'chooseC'}),
]);
const definition = {
  presentTrigger: () => ({}),
  presentOption: () => ({}),
};
const props = {key: 'select', open: true, onToggle: 'toggle', items};
const state = node => node.props.stateValues;
const choices = node => node.children[1].children;

test('multi-select retains hidden selection, item action and identity across filtering and reorder', () => {
  const Select = select.define('Multi', { ...definition, mode: 'multiple' });
  const selected = Object.freeze(['a', 9007199254740993n, 'offscreen']);
  const first = choices(Select({...props, selected}));
  assert.deepEqual(first.map(node => state(node).selected), [true, false, true]);
  assert.deepEqual(first.map(node => state(node).disabled), [false, true, false]);
  assert.deepEqual(first.map(node => node.events.click), ['chooseA', 'chooseB', 'chooseC']);
  const filtered = choices(Select({...props, items: [items[2], items[0]], selected}));
  assert.deepEqual(filtered.map(node => node.key), [first[2].key, first[0].key]);
  assert.deepEqual(filtered.map(node => state(node).selected), [true, true]);
  assert.deepEqual(selected, ['a', 9007199254740993n, 'offscreen']);
  const blocked = choices(Select({...props, selected, readOnly: true}));
  assert.ok(blocked.every(node => state(node).disabled));
  assert.deepEqual(blocked.map(node => state(node).selected), [true, false, true]);
});

test('closed and anchored presentations do not enumerate option data; selection is detached', () => {
  const selected = ['a', 'hidden'];
  let received;
  const def = {...definition, mode: 'multiple', presentTrigger: snapshot => {
    received = snapshot.selected;
    assert.ok(Object.isFrozen(received));
    assert.throws(() => received.push('b'), TypeError);
    return {};
  }};
  const neverItems = new Proxy([], {get() { throw Error('options read'); }});
  const Select = select.define('Closed', def);
  const closed = Select({...props, open: false, items: neverItems, selected});
  assert.equal(closed.children.length, 1);
  assert.deepEqual(received, selected);
  assert.notEqual(received, selected);
  const Anchored = select.defineAnchored('Anchored', def);
  const anchor = Anchored.Anchor({...props, items: neverItems, selected});
  assert.equal(anchor.children.length, 1);
  const detached = Anchored.Surface({key: 'options', items, selected});
  assert.deepEqual(detached.children.map(node => state(node).selected), [true, false, false]);
  assert.equal(state(anchor.children[0]).selected, true); // open, not selection cardinality
  const detachedState = select.anchorState({selected, open: true, readOnly: true}, 'multiple');
  selected.push('b');
  assert.deepEqual(detachedState.selected, ['a', 'hidden']);
  assert.equal(detachedState.open, true);
  assert.equal(detachedState.blocked, true);
});

test('combo query and multi-selection share one immutable selection snapshot', () => {
  const seen = [];
  const Combo = comboBox.define('Combo', {...definition, mode: 'multiple',
    presentTrigger: snapshot => { seen.push(snapshot.selected); return {}; },
    presentQuery: snapshot => { seen.push(snapshot.selected); assert.equal(snapshot.query, 'ab'); return {}; },
  });
  const node = Combo({...props, selected: ['a'], selectedText: 'A', query: 'ab', onFocus: 'focus'});
  assert.equal(seen.length, 2);
  assert.equal(seen[0], seen[1]);
  assert.equal(node.children[0].children[0].events.click, 'focus');
  assert.deepEqual(choices(node).map(option => state(option).selected), [true, false, false]);
});

test('virtual multi-select delegates navigation handoff and mounts only the supplied window', () => {
  const Virtual = comboBox.defineAnchored('VirtualCombo', {...definition, mode: 'multiple',
    virtualId: 'native-index', presentQuery: () => ({}),
  });
  const surface = Virtual.Surface({key: 'options', items: [items[2]], selected: ['a', items[2].id]});
  assert.equal(surface.type, 'scroll');
  assert.equal(surface.children.length, 1);
  assert.equal(surface.children[0].children[0].events.click, 'chooseC');
  assert.equal(state(surface.children[0].children[0]).selected, true);
  assert.equal(Virtual.navigation.axis, 'y');
  assert.ok(Virtual.navigation.focusTarget);
});

test('selection shape and duplicate keys fail closed; existing single mode stays compatible', () => {
  const Single = select.define('Single', definition);
  assert.deepEqual(choices(Single({...props, selected: 'b'})).map(node => state(node).selected), [false, true, false]);
  assert.deepEqual(choices(Single({...props, selected: null})).map(node => state(node).selected), [false, false, false]);
  assert.throws(() => Single({...props, selected: ['a']}), TypeError);
  const Multi = select.define('MultiInvalid', {...definition, mode: 'multiple'});
  for (const selected of [null, 'a', ['a', 'a'], [NaN], [''], [undefined], new Array(1)]) {
    assert.throws(() => Multi({...props, selected, open: false}), TypeError);
  }
  assert.deepEqual(choices(Multi({...props, selected: []})).map(node => state(node).selected), [false, false, false]);
  assert.throws(() => select.define('Bad', {...definition, mode: 'other'}), TypeError);
  assert.throws(() => select.anchorState({selected: 'a', open: true}, 'other'), TypeError);
});

test('outer modifiers retain the existing action and controlled selection guards', () => {
  const Multi = select.define('Guarded', {...definition, mode: 'multiple'});
  const input = {...props, selected: ['a']};
  const styled = Multi({...input, modifiers: [ui.styleModifier({padding: 4})]});
  assert.ok(state(choices(styled)[0]).selected);
  assert.throws(() => Multi({...input, modifiers: [node => {
    node.children[1].children[0].events.click = 'other';
    return node;
  }]}), TypeError);
});
