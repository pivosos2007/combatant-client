/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent, validateOwnedDecoration } from './control.js';
import { collection, readKeySet } from './collection.js';

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(name + ' must be boolean.');
  return value;
}

function record(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new TypeError(label + ' must be an object.');
  }
  return value;
}

function guardRow(node, expected) {
  validateOwnedShell(node, expected.children);
  if (expected.selectable) revalidateOwnedComponent(node.children[0]);
  else validateOwnedDecoration(node.children[0]);
  revalidateOwnedComponent(node.children[1]);
  revalidateOwnedComponent(node.children[2]);
}

function guardRows(node, expected) {
  validateOwnedShell(node, expected);
  for (const row of node.children) revalidateOwnedComponent(row);
}

function compileRow(id, definition) {
  if (typeof id !== 'string' || !id.trim()) throw new TypeError('Reorder requires a nonblank ID.');
  record(definition, 'Reorder definition');
  for (const field of Object.keys(definition)) {
    if (!['presentItem', 'presentMove', 'motions', 'selectionMode', 'selectionMotions'].includes(field)) throw new TypeError('Unknown reorder field: ' + field);
  }
  const { presentItem, presentMove, motions, selectionMode = 'none', selectionMotions } = definition;
  if (selectionMode !== 'none' && selectionMode !== 'single' && selectionMode !== 'multiple') {
    throw new TypeError('Unknown reorder selection mode.');
  }
  const selectable = selectionMode !== 'none';
  if (!selectable && selectionMotions !== undefined) throw new TypeError('Selection motions require selectable reorder.');
  if (typeof presentItem !== 'function' || typeof presentMove !== 'function') {
    throw new TypeError('Reorder requires item and move presentations.');
  }
  const Move = control.defineButton('@reorder:move:' + id, 'action', { motions, present: presentMove });
  const Select = selectable ? control.defineButton('@reorder:select:' + id,
    selectionMode === 'single' ? 'radio' : 'toggle', { motions: selectionMotions,
      present: (props, scope) => presentItem(props.item, props.context, Object.freeze({
        selected: props.selected, disabled: props.disabled, readOnly: props.readOnly,
      }), scope) }) : null;
  // The row identity lives inside the existing keyed/virtual collection wrapper, not its index.
  const Row = ui.component('@reorder:row:' + id, {}, (props, scope) => {
    const { item, itemKey, context } = props;
    const disabled = item.disabled === undefined ? false : flag(item.disabled, 'Item disabled');
    const blocked = context.disabled || context.readOnly || disabled;
    const canMoveEarlier = flag(item.canMoveEarlier, 'canMoveEarlier');
    const canMoveLater = flag(item.canMoveLater, 'canMoveLater');
    const onMoveEarlier = item.onMoveEarlier, onMoveLater = item.onMoveLater;
    if (typeof onMoveEarlier !== 'string' || !onMoveEarlier.trim() ||
        typeof onMoveLater !== 'string' || !onMoveLater.trim() || onMoveEarlier === onMoveLater) {
      throw new TypeError('Reorder requires distinct native move action references.');
    }
    const onSelect = selectable ? item.onSelect : undefined;
    if (selectable && (typeof onSelect !== 'string' || !onSelect.trim() ||
        onSelect === onMoveEarlier || onSelect === onMoveLater)) {
      throw new TypeError('Reorder selection requires a distinct native action reference.');
    }
    const body = selectable
      ? Select({ key: 'selection', item, context: context.data, onClick: onSelect,
          selected: context.selected.has(itemKey), disabled: blocked, readOnly: context.readOnly,
          reducedMotion: context.reducedMotion })
      : control.decoration(presentItem(item, context.data));
    const earlier = Move({ key: 'earlier', item, direction: 'earlier', context: context.data,
      onClick: onMoveEarlier, disabled: blocked || !canMoveEarlier, reducedMotion: context.reducedMotion });
    const later = Move({ key: 'later', item, direction: 'later', context: context.data,
      onClick: onMoveLater, disabled: blocked || !canMoveLater, reducedMotion: context.reducedMotion });
    const root = ui.row({ key: scope.key, interactive: false, pointerEvents: 'none',
      children: [body, earlier, later] });
    return guardComponentRoot(root, guardRow, { children: captureOwnedChildren(root.children), selectable });
  });
  return {
    keyOf: item => record(item, 'Reorder item').id,
    selectionMode,
    render: (item, itemKey, context) => Row({ key: 'row', item, itemKey, context }),
  };
}

function snapshot(props, selectionMode) {
  const keys = props.selectedKeys;
  if (selectionMode === 'none' && keys !== undefined) throw new TypeError('Selection requires selectable reorder.');
  const selected = selectionMode === 'none' ? null : readKeySet(keys, 'selected reorder keys');
  if (selectionMode === 'single' && keys.length > 1) throw new TypeError('Single reorder selection admits at most one key.');
  return { selected, disabled: flag(props.disabled === undefined ? false : props.disabled, 'disabled'),
    readOnly: flag(props.readOnly === undefined ? false : props.readOnly, 'readOnly'),
    reducedMotion: flag(props.reducedMotion === undefined ? false : props.reducedMotion, 'reducedMotion'),
    data: props.context };
}

/** Renders controlled items in host order. No reorder, draft, or index is stored in JS. */
function define(id, definition) {
  const { keyOf, render, selectionMode } = compileRow(id, definition);
  const rows = collection.keyed(id, keyOf, render);
  return ui.component(id, {}, (props, scope) => {
    if (!Array.isArray(props.items)) throw new TypeError('Reorder items must be an array.');
    if (!scope.localKey.trim()) throw new TypeError('Reorder requires a stable nonblank owner key.');
    if (scope.children.length || Object.keys(scope.slots).length) throw new TypeError('Reorder owns its rows.');
    const root = ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children: rows(props.items, snapshot(props, selectionMode)) });
    return guardComponentRoot(root, guardRows, captureOwnedChildren(root.children));
  });
}

/** id is the exact native index ID. Availability is supplied for the full source, not window edges. */
function defineVirtual(id, definition) {
  const { keyOf, render, selectionMode } = compileRow(id, definition);
  const Window = collection.virtual(id, 'y', keyOf, render);
  return function virtualReorder(props) {
    record(props, 'Virtual reorder props');
    const { disabled, readOnly, reducedMotion, context, selectedKeys, ...window } = props;
    return Window({ ...window, context: snapshot({ disabled, readOnly, reducedMotion, context, selectedKeys }, selectionMode) });
  };
}

export const reorder = Object.freeze({ define, virtual: defineVirtual });
