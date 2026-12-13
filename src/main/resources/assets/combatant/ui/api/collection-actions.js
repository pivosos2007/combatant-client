/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { collection, readKeySet } from './collection.js';

const OPTIONS = ['selectionMode', 'selectedKeys', 'disabled', 'readOnly'];
const EMPTY = Object.freeze([]);

function flag(value, name) {
  if (value === undefined) return false;
  if (typeof value !== 'boolean') throw new TypeError(`${name} must be boolean.`);
  return value;
}

function action(value, name) {
  if (value === undefined) return null;
  if (typeof value !== 'string' || !value.trim()) throw new TypeError(`${name} must be a registered action reference.`);
  return value;
}

/** A transient projection of controlled selection and independent removal policy.
 * Validate the entire supplied snapshot before a consumer truncates visible rows.
 * Action references are presentation inputs; the native owner still admits activation. */
function project(items, options = {}) {
  if (!Array.isArray(items)) throw new TypeError('Collection action items must be an array.');
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Collection action options must be a plain object.');
  }
  for (const key of Reflect.ownKeys(options)) {
    if (!OPTIONS.includes(key)) throw new TypeError(`Unknown collection action option: ${String(key)}`);
  }
  const { selectionMode = 'none', selectedKeys = EMPTY } = options;
  if (selectionMode !== 'none' && selectionMode !== 'single' && selectionMode !== 'multiple') {
    throw new TypeError('Unknown collection selection mode.');
  }
  const selected = readKeySet(selectedKeys, 'selected collection action keys');
  if (selectionMode === 'none' && selectedKeys.length || selectionMode === 'single' && selectedKeys.length > 1) {
    throw new TypeError('Selection does not match the collection selection mode.');
  }
  const disabled = flag(options.disabled, 'Collection disabled');
  const readOnly = flag(options.readOnly, 'Collection readOnly');
  const selectable = selectionMode !== 'none';
  const seen = new Set();
  const rows = new Array(items.length);
  for (let i = 0; i < items.length; i++) {
    const item = items[i];
    if (!item || typeof item !== 'object' || Array.isArray(item)) throw new TypeError('Invalid collection action item.');
    const key = item.id;
    if (!collection.isKey(key) || seen.has(key)) throw new TypeError('Invalid or duplicate collection action key.');
    seen.add(key);
    const itemDisabled = flag(item.disabled, 'Item disabled');
    const itemReadOnly = flag(item.readOnly, 'Item readOnly');
    const removable = flag(item.removable, 'Item removable');
    const blocked = disabled || readOnly || itemDisabled || itemReadOnly;
    const select = action(item.onSelect, 'Selection action');
    const remove = action(item.onRemove, 'Removal action');
    if (!blocked && selectable && select === null) throw new TypeError('Selectable item requires an action reference.');
    if (!blocked && removable && remove === null) throw new TypeError('Removable item requires an action reference.');
    rows[i] = Object.freeze({ item, key, selected: selected.has(key), selectable, removable,
      disabled: disabled || itemDisabled, readOnly: readOnly || itemReadOnly, blocked,
      selectionAction: !blocked && selectable ? select : null,
      removalAction: !blocked && removable ? remove : null });
  }
  return Object.freeze(rows);
}

export const collectionActions = Object.freeze({ project });
