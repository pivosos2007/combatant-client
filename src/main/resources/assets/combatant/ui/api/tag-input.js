/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, validateOwnedDecoration,
  revalidateOwnedComponent } from './control.js';
import { collection } from './collection.js';
import { collectionActions } from './collection-actions.js';
import { textField } from './text-field.js';

const MAX_TAGS = 1024;
const PRESENTATION_FIELDS = ['class', 'style', 'children'];
const GROUP_FIELDS = ['selectionMotions', 'removalMotions', 'presentTag', 'presentRemove', 'itemStyle'];
const INPUT_FIELDS = [...GROUP_FIELDS, 'editorMotions', 'addMotions', 'presentEditor', 'presentAdd'];

function fields(value, allowed, label) {
  if (!value || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(label + ' must be a plain object.');
  }
  for (const key of Reflect.ownKeys(value)) {
    if (!allowed.includes(key)) throw new TypeError('Unknown ' + label + ' field: ' + String(key));
  }
  return value;
}

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(name + ' must be boolean.');
  return value;
}

function action(value, label) {
  if (typeof value !== 'string' || !value.trim()) throw new TypeError(label + ' requires an action reference.');
  return value;
}

function requireOwnedContent(scope) {
  if (scope.children.length || Object.keys(scope.slots).length) {
    throw new TypeError('Tag content must come from its presentation definitions.');
  }
}

// A removal button is a sibling, never an input descendant of the selection button.
function guardShell(node, expected) {
  validateOwnedShell(node, expected);
  for (const child of node.children) revalidateOwnedComponent(child);
}

function shell(type, key, style, className, children) {
  const node = ui.node(type, { key, style, class: className, interactive: false, pointerEvents: 'none', children });
  return guardComponentRoot(node, guardShell, captureOwnedChildren(node.children));
}

function passive(key, view) {
  const { style, class: className, children } = fields(view, PRESENTATION_FIELDS, 'tag presentation');
  const node = control.decoration(ui.panel({ key, style, class: className, children }));
  return guardComponentRoot(node, validateOwnedDecoration, undefined);
}

/**
 * Projects a complete bounded eager tag snapshot using the shared collection policy.
 * Capture lexical references before invoking a kit. Blocked owners with a supplied
 * reference stay mounted; a missing reference is never replaced with a dummy action.
 */
function projectTags(props) {
  if (!Array.isArray(props.items)) throw new TypeError('Tag items must be an array.');
  if (props.items.length > MAX_TAGS) throw new RangeError('Tag group exceeds the eager item limit.');
  const direction = props.direction;
  if (direction !== 'row' && direction !== 'column') throw new TypeError('Invalid tag direction.');
  const rows = collectionActions.project(props.items, {
    selectionMode: props.selectionMode, selectedKeys: props.selectedKeys,
    disabled: props.disabled, readOnly: props.readOnly,
  });
  return rows.map(row => {
    const select = row.selectable ? row.item.onSelect : undefined;
    const remove = row.removable ? row.item.onRemove : undefined;
    if (select !== undefined) action(select, 'Tag selection');
    if (remove !== undefined) action(remove, 'Tag removal');
    if ((row.selectionAction !== null && row.selectionAction !== select) ||
        (row.removalAction !== null && row.removalAction !== remove)) {
      throw new TypeError('Tag action snapshot changed during projection.');
    }
    return { row, select, remove };
  });
}

/** Compiles one keyed native flow presentation for both tag group and tag input. */
function compileRows(id, definition) {
  const { presentTag, presentRemove, itemStyle, selectionMotions, removalMotions } = definition;
  if (typeof presentTag !== 'function' || typeof presentRemove !== 'function' ||
      (itemStyle !== undefined && typeof itemStyle !== 'function')) {
    throw new TypeError('Tag group requires tag and removal presentations.');
  }
  const Select = control.defineButton('@tag:select:' + id, 'toggle', {
    motions: selectionMotions,
    present: ({ row }) => presentTag(row),
  });
  const Remove = control.defineButton('@tag:remove:' + id, 'action', {
    motions: removalMotions,
    present: ({ row }) => presentRemove(row),
  });
  return collection.keyed('@tag:items:' + id, entry => entry.row.key, ({ row, select, remove }, _key, reducedMotion) => {
    const primary = select === undefined ? passive('label', presentTag(row)) :
      Select({ key: 'label', row, onClick: select, selected: row.selected,
        disabled: row.blocked, reducedMotion });
    const children = [primary];
    if (row.removable) {
      children.push(remove === undefined ? passive('remove', presentRemove(row)) :
        Remove({ key: 'remove', row, onClick: remove, disabled: row.blocked, reducedMotion }));
    }
    return shell('row', 'item', itemStyle?.(row), undefined, children);
  });
}

const DEFAULTS = Object.freeze({ direction: 'row', disabled: false, readOnly: false, reducedMotion: false });

/**
 * Defines a controlled eager tag group. Selection/removal use independent existing
 * native buttons; tags without an admitted lexical action have passive presentation.
 * Native row/column layout measures the cells; wrapping and overflow partition are not managed here.
 */
function defineGroup(id, definition) {
  const render = compileRows(id, fields(definition, GROUP_FIELDS, 'tag group definition'));
  return ui.component(id, DEFAULTS, (props, scope) => {
    requireOwnedContent(scope);
    const reduced = flag(props.reducedMotion, 'Tag reducedMotion');
    const rows = projectTags(props);
    return shell(props.direction, scope.key, props.style, props.class, render(rows, reduced));
  });
}

/**
 * Defines tag-input chrome over the same keyed group, native text-field focus and
 * a separate host add action. The editor lease is text-free; tokenization, draft,
 * admission, selections and model writes belong to the native owner.
 */
function defineNativeInput(id, definition) {
  fields(definition, INPUT_FIELDS, 'tag input definition');
  const { presentEditor, presentAdd, editorMotions, addMotions } = definition;
  if (typeof presentEditor !== 'function' || typeof presentAdd !== 'function') {
    throw new TypeError('Tag input requires editor and add presentations.');
  }
  const render = compileRows(id, definition);
  const Focus = textField.defineNative('@tag:editor:' + id, { motions: editorMotions, present: presentEditor });
  const Add = control.defineButton('@tag:add:' + id, 'action', { motions: addMotions, present: presentAdd });
  return ui.component(id, DEFAULTS, (props, scope) => {
    requireOwnedContent(scope);
    for (const forbidden of ['text', 'value', 'onClick', 'onSecondaryClick', 'onAuxiliaryClick']) {
      if (Object.hasOwn(props, forbidden)) throw new TypeError('Tag input cannot own ' + forbidden + '.');
    }
    const disabled = flag(props.disabled, 'Tag disabled');
    const readOnly = flag(props.readOnly, 'Tag readOnly');
    const reducedMotion = flag(props.reducedMotion, 'Tag reducedMotion');
    const canAdd = flag(props.canAdd, 'Tag canAdd');
    const onFocus = action(props.onFocus, 'Tag focus');
    const onAdd = action(props.onAdd, 'Tag add');
    const rows = projectTags(props);
    // Focus validates the source before any tag presenter is called.
    const editor = Focus({ key: 'editor', editor: props.editor, onFocus,
      disabled, readOnly, reducedMotion });
    const tags = shell(props.direction, 'tags', props.tagsStyle, undefined, render(rows, reducedMotion));
    const add = Add({ key: 'add', canAdd, readOnly, onClick: onAdd,
      disabled: disabled || readOnly || !canAdd, reducedMotion });
    return shell('column', scope.key, props.style, props.class, [tags, editor, add]);
  });
}

export const tagGroup = Object.freeze({ define: defineGroup });
export const tagInput = Object.freeze({ defineNative: defineNativeInput });
