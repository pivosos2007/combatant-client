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
const { tagGroup, tagInput } = await import(new URL('tag-input.js', api));
const { renderTracked } = await import(new URL('dependency_tracking.js', api));

const items = [
  Object.freeze({ id: 1, label: 'Number', onSelect: 'select:number', removable: true, onRemove: 'remove:number' }),
  Object.freeze({ id: '1', label: 'String', onSelect: 'select:string', removable: true, onRemove: 'remove:string', readOnly: true }),
  Object.freeze({ id: 1n, label: 'Bigint', disabled: true, removable: true }),
];
let seen = [], removals = [];
const definition = {
  selectionMotions: { selected: 120 }, removalMotions: { hover: 100 },
  itemStyle: row => ({ gap: row.selected ? 2 : 1 }),
  presentTag: row => {
    assert(Object.isFrozen(row));
    seen.push(row);
    return { children: ui.text(row.item.label) };
  },
  presentRemove: row => {
    removals.push(row);
    return { children: ui.text('Remove') };
  },
};
const Group = tagGroup.define('fixture:tag-group', definition);
const props = { key: 'tags', items, selectionMode: 'multiple', selectedKeys: [1, 1n] };
const group = Group(props);
assert.equal(group.type, 'row');
assert.equal(group.children.length, 3);
const [a,b,c] = group.children;
assert.equal(new Set(group.children.map(node => node.key)).size, 3);
assert.deepEqual(seen.map(row => [row.selected, row.blocked, row.selectionAction, row.removalAction]),
  [[true,false,'select:number','remove:number'],[false,true,null,null],[true,true,null,null]]);
assert.equal(removals.length, 3);
assert.deepEqual(a.children.map(node => node.type), ['button','button']);
assert.equal(a.children[0].props.stateValues.selected, true);
assert.equal(a.children[0].events.click, 'select:number');
assert.equal(a.children[1].events.click, 'remove:number');
assert.equal(b.children[0].props.disabled, true);
assert.equal(b.children[1].props.disabled, true);
assert.equal(b.children[0].events.click, 'select:string');
assert.equal(b.children[1].events.click, 'remove:string');
assert.deepEqual(c.children.map(node => node.type), ['panel','panel']);
assert.deepEqual(c.children.map(node => node.events), [{},{}]);
assert.equal(c.children[0].props.pointerEvents, 'none');
assert.equal(c.style.gap, 2);
assert.equal(group.props.interactive, false);
assert.equal(a.props.interactive, false);

const moved = Group({ ...props, items: [items[2],items[0],items[1]], direction: 'column', reducedMotion: true });
assert.equal(moved.type, 'column');
assert.deepEqual(moved.children.map(node => node.key), [c.key,a.key,b.key]);
assert.deepEqual(moved.children[1].children.map(node => node.key), a.children.map(node => node.key));
assert.equal(moved.children[1].children[0].props.stateMotions.selected.durationMs, 0);
assert.equal(moved.children[1].children[1].props.stateMotions.hover.durationMs, 0);
assert.equal(a.children[0].props.stateMotions.selected.durationMs, 120);
const blocked = Group({ ...props, readOnly: true });
assert.equal(blocked.children[0].children[0].props.disabled, true);
assert.equal(blocked.children[0].children[1].props.disabled, true);
assert.equal(blocked.children[0].children[0].props.stateValues.selected, true);
const noSelection = Group({ items: [items[0]], selectionMode: 'none' });
assert.deepEqual(noSelection.children[0].children.map(node => node.type), ['panel','button']);
assert.equal(noSelection.children[0].children[1].events.click, 'remove:number');
const noRemoval = Group({ items: [{ id: 'tag', label:'Permanent', onRemove: 'unused' }] });
assert.equal(noRemoval.children[0].children.length, 1);
assert.equal(noRemoval.children[0].children[0].type, 'panel');
assert.equal(Group({ items: [] }).children.length, 0);

const calls = seen.length;
for (const invalid of [
  { ...props, items: [items[0], items[0]] },
  { ...props, items: [items[0], { id: 'bad', removable: true, onSelect: 'valid' }] },
  { ...props, items: [items[0], { id: 'bad' }] },
  { ...props, items: [items[0], { id: 'bad', disabled: true, onSelect: '' }] },
  { ...props, selectedKeys: [1,1] },
  { ...props, selectionMode: 'single' },
  { ...props, direction: 'wrap' },
  { ...props, reducedMotion: null },
  { ...props, items: new Array(1025) },
  { ...props, children: ui.text('Unowned') },
]) assert.throws(() => Group(invalid));
assert.equal(seen.length, calls);

// A label presenter cannot introduce nested input. A custom root modifier cannot
// replace or re-enable a separately owned action, even through a tag row.
const ActiveDecoration = tagGroup.define('fixture:bad', {
  presentTag: () => ({ children: ui.button({ onClick: 'unexpected' }) }),
  presentRemove: () => ({ children: ui.text('Remove') }),
});
assert.throws(() => ActiveDecoration({ items: [{ id:'x' }] }), TypeError);
assert.throws(() => ActiveDecoration({ items: [{ id:'x', onSelect:'x' }], selectionMode:'single' }), TypeError);
assert.throws(() => Group({ ...props, modifiers: [node => {
  node.children[1].children[1].props.disabled = false;
  return node;
}] }), TypeError);
assert.throws(() => Group({ ...props, modifiers: [node => {
  node.children[2].children[0].events.click = 'injected';
  return node;
}] }), TypeError);
assert.throws(() => Group({ ...props, modifiers: [node => ({ ...node, children: node.children.slice(1) })] }), TypeError);

let editorProps, addProps;
const Input = tagInput.defineNative('fixture:tag-input', {
  ...definition,
  editorMotions: { focusVisible: 80 }, addMotions: { hover: 50 },
  presentEditor: props => {
    editorProps = props;
    return { children: ui.text('Editor chrome') };
  },
  presentAdd: props => {
    addProps = props;
    return { children: ui.text('Add') };
  },
});
const editor = Object.freeze({ available: false, editing: false, draft: 'private draft', preedit:'private preedit' });
const editorInput = { ...props, editor, onFocus: 'editor:focus', canAdd: false, onAdd: 'editor:add' };
const input = Input(editorInput);
assert.equal(input.type, 'column');
assert.deepEqual(input.children.map(node => node.type), ['row','button','button']);
assert.deepEqual(editorProps.editor, { available:false, editing:false });
assert(!Object.hasOwn(editorProps, 'text') && !Object.hasOwn(editorProps, 'value'));
assert.equal(input.children[1].events.click, 'editor:focus');
assert.equal(input.children[1].props.disabled, false);
assert.equal(input.children[2].events.click, 'editor:add');
assert.equal(input.children[2].props.disabled, true);
assert.equal(addProps.canAdd, false);
assert(!JSON.stringify(input, (_key,value) => typeof value === 'bigint' ? String(value) : value).includes('private'));
const next = Input({ ...editorInput, items: [], editor: { available:true, editing:false, generation: 9007199254740993n },
  canAdd:true });
assert.equal(next.children[0].key, input.children[0].key);
assert.equal(next.children[1].key, input.children[1].key);
assert.equal(next.children[2].key, input.children[2].key);
assert.equal(next.children[2].props.disabled, false);
assert.equal(editorProps.editor.generation, 9007199254740993n);
const locked = Input({ ...editorInput, canAdd:true, readOnly:true, reducedMotion:true });
assert.equal(locked.children[1].props.disabled, true);
assert.equal(locked.children[2].props.disabled, true);
assert.equal(locked.children[0].children[0].children[0].props.disabled, true);
assert.equal(locked.children[2].props.stateMotions.hover.durationMs, 0);
assert.equal(locked.children[1].props.stateMotions.focusVisible.durationMs, 0);
const before = seen.length;
for (const invalid of [
  { ...editorInput, editor: undefined }, { ...editorInput, editor: { available:false, editing:true } },
  { ...editorInput, text: 'not admitted' }, { ...editorInput, value: 'not admitted' },
  { ...editorInput, canAdd: 'true' }, { ...editorInput, onFocus:'' }, { ...editorInput, onAdd:'' },
]) assert.throws(() => Input(invalid), TypeError);
assert.equal(seen.length, before);
assert.throws(() => Input({ ...editorInput, modifiers: [node => {
  node.children[0].children[0].children[1].events.click = 'wrong';
  return node;
}] }), TypeError);
assert.throws(() => Input({ ...editorInput, modifiers: [node => {
  node.children[2].props.disabled = false;
  return node;
}] }), TypeError);

const tracked = renderTracked(ctx => Input({ key:'tracked', direction:'row', selectionMode:'multiple',
  items:ctx.props.items, selectedKeys:ctx.props.selectedKeys, editor:ctx.props.editor,
  canAdd:ctx.props.canAdd, onFocus:'focus', onAdd:'add' }),
{ props: { items: [items[0]], selectedKeys:[1], editor:{ available:false, editing:false }, canAdd:true } });
assert.equal(tracked.tree.children[0].children[0].children[0].props.stateValues.selected, true);
for (const path of ['props.items.0.id', 'props.items.0.label', 'props.items.0.onSelect',
  'props.items.0.onRemove', 'props.selectedKeys.0', 'props.editor.available', 'props.canAdd']) {
  assert.ok(tracked.dependencies.some(([kind, segments]) => kind === 'value' && segments.join('.') === path), path);
}

console.log('Controlled tag input PASS');
