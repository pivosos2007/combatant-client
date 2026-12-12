/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent, validateOwnedDecoration } from './control.js';
import { collection } from './collection.js';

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
  validateOwnedShell(node, expected);
  validateOwnedDecoration(node.children[0]);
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
    if (!['presentItem', 'presentMove', 'motions'].includes(field)) throw new TypeError('Unknown reorder field: ' + field);
  }
  const { presentItem, presentMove, motions } = definition;
  if (typeof presentItem !== 'function' || typeof presentMove !== 'function') {
    throw new TypeError('Reorder requires item and move presentations.');
  }
  const Move = control.defineButton('@reorder:move:' + id, 'action', { motions, present: presentMove });
  // The row identity lives inside the existing keyed/virtual collection wrapper, not its index.
  const Row = ui.component('@reorder:row:' + id, {}, (props, scope) => {
    const { item, context } = props;
    const disabled = item.disabled === undefined ? false : flag(item.disabled, 'Item disabled');
    const blocked = context.disabled || context.readOnly || disabled;
    const canMoveEarlier = flag(item.canMoveEarlier, 'canMoveEarlier');
    const canMoveLater = flag(item.canMoveLater, 'canMoveLater');
    const onMoveEarlier = item.onMoveEarlier, onMoveLater = item.onMoveLater;
    if (typeof onMoveEarlier !== 'string' || !onMoveEarlier.trim() ||
        typeof onMoveLater !== 'string' || !onMoveLater.trim() || onMoveEarlier === onMoveLater) {
      throw new TypeError('Reorder requires distinct native move action references.');
    }
    const body = control.decoration(presentItem(item, context.data));
    const earlier = Move({ key: 'earlier', item, direction: 'earlier', context: context.data,
      onClick: onMoveEarlier, disabled: blocked || !canMoveEarlier, reducedMotion: context.reducedMotion });
    const later = Move({ key: 'later', item, direction: 'later', context: context.data,
      onClick: onMoveLater, disabled: blocked || !canMoveLater, reducedMotion: context.reducedMotion });
    const root = ui.row({ key: scope.key, interactive: false, pointerEvents: 'none',
      children: [body, earlier, later] });
    return guardComponentRoot(root, guardRow, captureOwnedChildren(root.children));
  });
  return {
    keyOf: item => record(item, 'Reorder item').id,
    render: (item, _key, context) => Row({ key: 'row', item, context }),
  };
}

function snapshot(props) {
  return { disabled: flag(props.disabled === undefined ? false : props.disabled, 'disabled'),
    readOnly: flag(props.readOnly === undefined ? false : props.readOnly, 'readOnly'),
    reducedMotion: flag(props.reducedMotion === undefined ? false : props.reducedMotion, 'reducedMotion'),
    data: props.context };
}

/** Renders controlled items in host order. No reorder, draft, or index is stored in JS. */
function define(id, definition) {
  const { keyOf, render } = compileRow(id, definition);
  const rows = collection.keyed(id, keyOf, render);
  return ui.component(id, {}, (props, scope) => {
    if (!Array.isArray(props.items)) throw new TypeError('Reorder items must be an array.');
    if (!scope.localKey.trim()) throw new TypeError('Reorder requires a stable nonblank owner key.');
    if (scope.children.length || Object.keys(scope.slots).length) throw new TypeError('Reorder owns its rows.');
    const root = ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children: rows(props.items, snapshot(props)) });
    return guardComponentRoot(root, guardRows, captureOwnedChildren(root.children));
  });
}

/** id is the exact native index ID. Availability is supplied for the full source, not window edges. */
function defineVirtual(id, definition) {
  const { keyOf, render } = compileRow(id, definition);
  const Window = collection.virtual(id, 'y', keyOf, render);
  return function virtualReorder(props) {
    record(props, 'Virtual reorder props');
    const { disabled, readOnly, reducedMotion, context, ...window } = props;
    return Window({ ...window, context: snapshot({ disabled, readOnly, reducedMotion, context }) });
  };
}

export const reorder = Object.freeze({ define, virtual: defineVirtual });
