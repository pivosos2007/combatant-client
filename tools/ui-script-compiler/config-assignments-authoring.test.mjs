/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const base = new URL('../../src/main/resources/assets/combatant/ui/', import.meta.url);
globalThis.__combatant_ui_contract = JSON.parse(readFileSync(new URL('api/ui.contract.json', base), 'utf8'));
globalThis.__combatant_ui_validation = process.argv.includes('--strict');
const { ui } = await import(new URL('api/ui.js', base));
globalThis.ui = ui;
const source = readFileSync(new URL('modules/clickgui/config_assignments.js', base), 'utf8');
const { render } = await import('data:text/javascript;base64,' + Buffer.from(
  source.replaceAll("from '../../api/", "from '" + new URL('api/', base).href)).toString('base64'));

let checks = 0;
const ok = (condition, message) => { assert.ok(condition, message); checks++; };
const eq = (actual, expected, message) => { assert.equal(actual, expected, message); checks++; };
const deep = (actual, expected, message) => { assert.deepEqual(actual, expected, message); checks++; };
const all = (node, out = []) => { out.push(node); for (const child of node.children) all(child, out); return out; };
const find = (root, key) => all(root).find(node => node.key === key);
const textOf = (root, key) => find(root, key)?.props.text;
const selectedRows = root => all(root).filter(node => node.type === 'button' &&
  node.key.startsWith('assignments:rows:item:') && node.props.stateValues?.selected === true)
  .map(node => node.key.slice('assignments:rows:item:'.length));
const rowButtons = root => all(root).filter(node => node.type === 'button' &&
  node.key.startsWith('assignments:rows:item:')).map(node => node.key.slice('assignments:rows:item:'.length));
const actionable = root => all(root).filter(node => node.type === 'button' &&
  node.events.click && !node.props.disabled && !node.props.stateValues?.disabled);
const disabled = root => all(root).filter(node => node.type === 'button' && node.props.disabled === true);
const stableKeys = root => all(root).map(node => node.key)
  .filter(key => key !== 'assignments:address:caret');

const labelKeys = ['back', 'title', 'connections', 'empty_profile', 'server', 'local', 'world_folder',
  'server_address', 'world_hint', 'server_hint', 'current_world', 'current_server', 'new_server',
  'save', 'remove', 'cancel', 'new_assignment', 'editing_assignment', 'deleting_assignment',
  'empty_target', 'invalid_target', 'unassigned', 'assigned_other', 'assigned_here', 'unsaved_move',
  'unsaved_new', 'unsaved_remove', 'unchanged', 'remove_confirm', 'discard_hint'];
const englishLabels = Object.fromEntries(labelKeys.map(key => [key, key]));
const russianLabels = Object.fromEntries(labelKeys.map(key => [key, 'RU:' + key]));

const baseRows = [
  { context: 'server-a.example', label: 'server-a.example', description: 'Server' },
  { context: 'local:My World', label: 'My World', description: 'Singleplayer world' },
  { context: 'play.example.com:25565', label: 'play.example.com:25565', description: 'Server' },
];
const props = (overrides = {}) => ({
  labels: englishLabels,
  colors: {},
  rows: baseRows.map(row => ({ ...row })),
  profileName: 'Profile 0',
  context: 'local:My World',
  value: 'My World',
  fieldEditing: false,
  fieldDisabled: false,
  local: true,
  currentAvailable: true,
  currentLabel: 'This world',
  editingExisting: true,
  pendingRemoval: false,
  assignedSummary: 'No changes',
  saveLabel: 'Save',
  canSave: false,
  canCancel: false,
  canRemove: true,
  ...overrides,
});
const scene = (overrides = {}, width = 716, height = 422) => render({ props: props(overrides), width, height });

// Stable row keys/actions survive reorder, label rename, selection move and deletion.
{
  const first = scene();
  deep(rowButtons(first), ['server-a.example', 'local:My World', 'play.example.com:25565']);
  deep(selectedRows(first), ['local:My World']);
  for (const context of rowButtons(first)) {
    const row = find(first, `assignments:rows:item:${context}`);
    eq(row.events.click, `assignments:edit:${context}`);
    eq(row.props.stateValues.selected, context === 'local:My World');
    eq(row.props.disabled, false);
  }
  const reordered = scene({
    rows: [
      { context: 'play.example.com:25565', label: 'Renamed server', description: 'Server' },
      { context: 'local:My World', label: 'Renamed world', description: 'Singleplayer world' },
      { context: 'server-a.example', label: 'server-a.example', description: 'Server' },
    ],
  });
  deep(rowButtons(reordered), ['play.example.com:25565', 'local:My World', 'server-a.example']);
  deep(selectedRows(reordered), ['local:My World']);
  for (const context of rowButtons(reordered)) {
    eq(find(reordered, `assignments:rows:item:${context}`).events.click, `assignments:edit:${context}`);
    eq(find(reordered, `assignments:rows:item:${context}:title`).key,
      `assignments:rows:item:${context}:title`);
  }
  eq(textOf(reordered, 'assignments:rows:item:local:My World:title'), 'Renamed world');
  eq(textOf(reordered, 'assignments:rows:item:play.example.com:25565:title'), 'Renamed server');

  const deleted = scene({
    rows: baseRows.filter(row => row.context !== 'local:My World'),
    context: 'play.example.com:25565',
    local: false,
    value: 'play.example.com:25565',
  });
  deep(rowButtons(deleted), ['server-a.example', 'play.example.com:25565']);
  deep(selectedRows(deleted), ['play.example.com:25565']);
  const stale = scene({ rows: baseRows.filter(row => row.context !== 'local:My World') });
  deep(selectedRows(stale), []);
  eq(find(stale, 'assignments:empty').style.opacity, 0);
}

// Empty lists and omitted hosts fields use stable defaults without invalid selected keys.
{
  const empty = render({ props: { labels: englishLabels, rows: [] } });
  deep(rowButtons(empty), []);
  deep(selectedRows(empty), []);
  eq(find(empty, 'assignments:empty').style.opacity, 1);
  eq(find(empty, 'assignments:empty').props.interactive, false);
  eq(find(empty, 'assignments:empty').props.pointerEvents, 'none');
  eq(find(empty, 'assignments:save').props.disabled, true);
  const minimal = render({ props: {} });
  eq(find(minimal, 'assignments:root').key, 'assignments:root');
  deep(rowButtons(minimal), []);
  eq(textOf(minimal, 'assignments:empty'), '');
  ok(!all(minimal).some(node => typeof node.props.text === 'string' && node.props.text === 'undefined'));
  const nonEmpty = scene({ rows: baseRows });
  eq(find(nonEmpty, 'assignments:empty').style.opacity, 0);
}

// Disabled action availability and Tab order follow owner flags, not row positions.
{
  for (const canSave of [false, true]) for (const canCancel of [false, true])
  for (const canRemove of [false, true]) for (const currentAvailable of [false, true])
  for (const fieldDisabled of [false, true]) {
    const flags = { canSave, canCancel, canRemove, currentAvailable, fieldDisabled, fieldEditing: true };
    const root = scene(flags);
    const expected = {
      save: canSave, cancel: canCancel, remove: canRemove, current_world: currentAvailable,
    };
    for (const [id, enabled] of Object.entries(expected)) {
      const node = find(root, `assignments:${id}`);
      eq(node.props.disabled, !enabled, id);
      eq(node.props.stateValues.disabled, !enabled, id);
      eq(node.events.click, `assignments:${id}`, id);
      eq(node.props.stateValues.disabled, !enabled, id);
    }
    const field = find(root, 'assignments:address');
    eq(field.props.disabled, fieldDisabled);
    eq(field.props.stateValues.disabled, fieldDisabled);
    eq(field.props.stateValues.focusVisual, !fieldDisabled);
    eq(!!find(root, 'assignments:address:caret'), !fieldDisabled);
    eq(field.events.click, 'assignments:address');
    const tabOrder = actionable(root).map(node => node.key);
    const expectedTab = ['assignments:back', ...rowButtons(root).map(context => `assignments:rows:item:${context}`)];
    if (!fieldDisabled) expectedTab.push('assignments:address');
    if (currentAvailable) expectedTab.push('assignments:current_world');
    expectedTab.push('assignments:new_server');
    if (canRemove) expectedTab.push('assignments:remove');
    if (canCancel) expectedTab.push('assignments:cancel');
    if (canSave) expectedTab.push('assignments:save');
    deep(tabOrder, expectedTab, JSON.stringify(flags));
    for (const node of disabled(root)) {
      ok(node.props.stateValues?.disabled === true || node.props.stateValues === undefined);
    }
  }
  const pending = scene({ pendingRemoval: true, fieldDisabled: false, fieldEditing: true,
    canSave: true, canCancel: true, canRemove: false, saveLabel: 'remove_confirm' });
  eq(find(pending, 'assignments:address').props.disabled, true);
  eq(find(pending, 'assignments:address').props.stateValues.focusVisual, false);
  eq(find(pending, 'assignments:address:caret'), undefined);
  eq(find(pending, 'assignments:remove').props.disabled, true);
  eq(textOf(pending, 'assignments:save:label'), 'remove_confirm');
  eq(textOf(pending, 'assignments:edit_mode'), 'deleting_assignment');
}

// Real state transitions: edit -> input/save/cancel -> conflict -> delete selected row -> reopen.
{
  const rows = [
    { context: 'local:My World', label: 'My World', description: 'Singleplayer world' },
    { context: 'play.example.com:25565', label: 'play.example.com:25565', description: 'Server' },
  ];
  const initial = scene({
    rows, context: '', value: '', fieldEditing: false, editingExisting: false, local: false,
    canSave: false, canCancel: false, canRemove: false, currentAvailable: false,
    assignedSummary: 'empty_target', saveLabel: 'save', currentLabel: 'current_server',
  });
  deep(selectedRows(initial), []);
  deep(actionable(initial).map(node => node.key).filter(key => key.startsWith('assignments:')),
    ['assignments:back', 'assignments:rows:item:local:My World',
      'assignments:rows:item:play.example.com:25565', 'assignments:address', 'assignments:new_server']);
  const rowKeySet = stableKeys(initial);
  eq(find(initial, 'assignments:rows:item:local:My World').events.click, 'assignments:edit:local:My World');

  const editing = scene({
    rows, context: 'local:My World', value: 'My World', fieldEditing: true,
    editingExisting: true, local: true, canSave: false, canCancel: false, canRemove: true,
    assignedSummary: 'unchanged', saveLabel: 'save',
  });
  deep(selectedRows(editing), ['local:My World']);
  eq(find(editing, 'assignments:address').props.stateValues.focusVisual, true);
  eq(!!find(editing, 'assignments:address:caret'), true);
  eq(find(editing, 'assignments:remove').props.disabled, false);
  eq(find(editing, 'assignments:save').props.disabled, true);
  deep(stableKeys(editing), rowKeySet);

  const typed = scene({
    ...{ rows, context: 'local:My World', value: 'My World Updated', fieldEditing: true,
      editingExisting: true, local: true, canSave: true, canCancel: true, canRemove: true,
      assignedSummary: 'unsaved_move' },
  });
  eq(find(typed, 'assignments:save').props.disabled, false);
  eq(find(typed, 'assignments:cancel').props.disabled, false);
  eq(textOf(typed, 'assignments:address:value'), '');
  eq(textOf(typed, 'assignments:assigned'), 'unsaved_move');
  deep(stableKeys(typed), rowKeySet);

  const conflict = scene({
    rows, context: 'play.example.com:25565', value: 'play.example.com:25565', fieldEditing: false,
    editingExisting: false, local: false, canSave: true, canCancel: true,
    assignedSummary: russianLabels.assigned_other, saveLabel: russianLabels.save,
    currentLabel: russianLabels.current_server, labels: russianLabels,
  });
  eq(textOf(conflict, 'assignments:assigned'), 'RU:assigned_other');
  eq(textOf(conflict, 'assignments:save:label'), 'RU:save');
  eq(textOf(conflict, 'assignments:title'), 'RU:title');
  deep(selectedRows(conflict), ['play.example.com:25565']);

  const cancelled = scene({
    rows, context: 'local:My World', value: 'My World', fieldEditing: false,
    editingExisting: true, local: true, canSave: false, canCancel: false, canRemove: true,
    assignedSummary: 'unchanged',
  });
  deep(selectedRows(cancelled), ['local:My World']);
  eq(find(cancelled, 'assignments:address').props.stateValues.focusVisual, false);
  eq(find(cancelled, 'assignments:address:caret'), undefined);
  eq(find(cancelled, 'assignments:save').props.disabled, true);
  deep(stableKeys(cancelled), rowKeySet);

  const deleting = scene({
    rows, context: 'local:My World', value: 'My World', fieldEditing: false, fieldDisabled: true,
    editingExisting: true, pendingRemoval: true, local: true, canSave: true, canCancel: true,
    canRemove: false, assignedSummary: 'unsaved_remove', saveLabel: 'remove_confirm',
  });
  eq(find(deleting, 'assignments:address').props.disabled, true);
  eq(find(deleting, 'assignments:save').props.disabled, false);
  eq(textOf(deleting, 'assignments:save:label'), 'remove_confirm');
  eq(textOf(deleting, 'assignments:edit_mode'), 'deleting_assignment');

  const afterDelete = scene({
    rows: rows.filter(row => row.context !== 'local:My World'), context: '', value: '',
    fieldEditing: false, editingExisting: false, local: false, canSave: false, canCancel: false,
    canRemove: false, currentAvailable: false, assignedSummary: 'empty_target', saveLabel: 'save',
  });
  deep(rowButtons(afterDelete), ['play.example.com:25565']);
  deep(selectedRows(afterDelete), []);
  const reopened = scene({
    rows, context: '', value: '', fieldEditing: false, editingExisting: false, local: false,
    canSave: false, canCancel: false, canRemove: false, currentAvailable: false,
    assignedSummary: 'empty_target', saveLabel: 'save',
  });
  deep(rowButtons(reopened), ['local:My World', 'play.example.com:25565']);
  deep(stableKeys(reopened), rowKeySet);
  ok(all(reopened).some(node => node.key === 'assignments:empty'));
}

// Long addresses/localization use preserved texts, wrapping and ellipsis bounded by cells.
{
  const longAddress = 'very-long-server-address.example.com:25565';
  const root = scene({
    labels: russianLabels,
    rows: [{ context: longAddress, label: longAddress, description: 'RU:server' }],
    context: longAddress, value: longAddress, local: false,
    profileName: 'Очень длинное имя профиля '.repeat(8),
    assignedSummary: 'Очень длинное описание конфликта '.repeat(8),
    saveLabel: 'RU:remove_confirm', currentLabel: 'RU:current_server',
  });
  eq(find(root, 'assignments:title').props.text, 'RU:title');
  eq(find(root, 'assignments:back:label').props.text, 'RU:back');
  eq(find(root, 'assignments:edit_mode').props.text, 'RU:editing_assignment');
  eq(find(root, 'assignments:save:label').props.text, 'RU:remove_confirm');
  eq(find(root, 'assignments:current_world:label').props.text, 'RU:current_server');
  eq(find(root, 'assignments:address:value').props.text, longAddress);
  for (const key of ['assignments:title', 'assignments:profile_name', 'assignments:connections',
    'assignments:edit_mode', 'assignments:address_label', 'assignments:assigned']) {
    const style = find(root, key).style;
    eq(style.whiteSpace, 'normal', key);
    eq(style.overflowWrap, 'break-word', key);
    eq(style.maxLines, 3, key);
  }
  for (const key of ['assignments:kind', 'assignments:rows:item:' + longAddress + ':title',
    'assignments:rows:item:' + longAddress + ':description', 'assignments:address:value']) {
    const style = find(root, key).style;
    eq(style.whiteSpace, 'nowrap', key);
    eq(style.textOverflow, 'ellipsis', key);
    eq(style.maxLines, 1, key);
  }
  eq(rowButtons(root)[0], longAddress);
  eq(find(root, `assignments:rows:item:${longAddress}`).events.click, `assignments:edit:${longAddress}`);
}

// Narrow and scaled logical sizes keep every authored action inside the root and keep Tab order.
{
  for (const [w, h] of [[716, 422], [619, 422], [420, 422], [320, 422], [240, 422]]) {
    const root = scene({}, w, h);
    const wrapper = find(root, 'assignments:root');
    eq(wrapper.style.width, w);
    eq(wrapper.style.height, h);
    eq(wrapper.style.overflow, 'hidden');
    for (const node of all(root)) {
      if (!node.key.endsWith(':position')) continue;
      const style = node.style;
      ok(Number.isFinite(style.left) && Number.isFinite(style.top), node.key);
      ok(Number.isFinite(style.width) && style.width >= 1, node.key);
      ok(Number.isFinite(style.height) && style.height >= 1, node.key);
      ok(style.left >= 0 && style.top >= 0, node.key);
      ok(style.left + style.width <= w + 0.01, `${node.key} overflows width ${w}: ${style.left}+${style.width}`);
      ok(style.top + style.height <= h + 0.01, `${node.key} overflows height ${h}: ${style.top}+${style.height}`);
    }
    const back = find(root, 'assignments:back:position').style;
    eq(back.left, 0);
    const field = find(root, 'assignments:address:position').style;
    const save = find(root, 'assignments:save:position').style;
    ok(field.left >= 0 && field.left + field.width <= w + 0.01);
    ok(save.left >= 0 && save.left + save.width <= w + 0.01);
    const list = find(root, 'assignments:list').style;
    ok(list.left >= 0 && list.width >= 1 && list.top >= 0 && list.height >= 1);
    ok(list.top + list.height <= h + 0.01);
    deep(actionable(root).map(node => node.key), [
      'assignments:back',
      'assignments:rows:item:server-a.example',
      'assignments:rows:item:local:My World',
      'assignments:rows:item:play.example.com:25565',
      'assignments:address', 'assignments:current_world', 'assignments:new_server',
      'assignments:remove',
    ]);
    if (w >= 620 && h >= 390) {
      ok(field.left > 350, 'wide layout keeps right column');
      ok(save.top > field.top + field.height, 'wide footer is below field');
    } else {
      ok(field.left === 0 && save.left + save.width <= w + 0.01, 'compact layout stacks columns');
    }
  }
}

console.log(`Config assignments authoring: ${checks} assertions`);
