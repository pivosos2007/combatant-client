/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { collection, readKeySet } from './collection.js';

const OPTIONS = ['selectionMode', 'selectedKeys', 'disabled', 'readOnly'];
const EMPTY = Object.freeze([]);

/**
 * Resolves an omitted policy flag to false; explicit null and non-booleans are invalid.
 * @param {unknown} value - Authored flag or undefined.
 * @param {string} name - Diagnostic field name.
 * @returns {boolean} The validated flag.
 * @throws {TypeError} If the supplied value is not a boolean or undefined.
 */
function flag(value, name) {
  if (value === undefined) return false;
  if (typeof value !== 'boolean') throw new TypeError(`${name} must be boolean.`);
  return value;
}

/**
 * Validates the lexical action reference without resolving a native registration.
 * @param {unknown} value - Authored action reference or undefined.
 * @param {string} name - Diagnostic field name.
 * @returns {string|null} The original nonblank reference, or null when omitted.
 * @throws {TypeError} If an explicit reference is not a nonblank string.
 */
function action(value, name) {
  if (value === undefined) return null;
  if (typeof value !== 'string' || !value.trim()) throw new TypeError(`${name} must be a registered action reference.`);
  return value;
}

/**
 * Projects the complete indexed item snapshot with a shared selection and blocking policy.
 * Both families validate all supplied rows before returning, including rows outside a visible
 * window. The group branch emits activation-only entries directly, without intermediate items.
 *
 * @param {readonly object[]} items - Original item records in array-index order.
 * @param {object} options - Controlled selection and group-wide disabled/read-only flags.
 * @param {boolean} group - True for onClick groups, false for selection/removal collections.
 * @returns {readonly object[]} Frozen rows retaining the original item references; no model data
 * is copied or frozen. Selection remains independent of blocking.
 * @throws {TypeError} If options, keys, flags or applicable action references are invalid.
 */
function projectRows(items, options, group) {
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
  for (let i = 0; i < rows.length; i++) {
    const item = items[i];
    if (!item || typeof item !== 'object' || Array.isArray(item)) throw new TypeError('Invalid collection action item.');
    const key = item.id;
    if (!collection.isKey(key) || seen.has(key)) throw new TypeError('Invalid or duplicate collection action key.');
    seen.add(key);
    const itemDisabled = flag(item.disabled, 'Item disabled');
    const itemReadOnly = flag(item.readOnly, 'Item readOnly');
    const select = action(group ? item.onClick : item.onSelect, group ? 'Group action' : 'Selection action');
    const effectiveDisabled = disabled || itemDisabled;
    // Missing group activation is a read-only condition even in selection mode none.
    const effectiveReadOnly = readOnly || itemReadOnly || (group && select === null);
    const blocked = effectiveDisabled || effectiveReadOnly;
    const isSelected = selected.has(key);
    if (group) {
      rows[i] = Object.freeze({ item, key, selected: isSelected,
        disabled: effectiveDisabled, readOnly: effectiveReadOnly, blocked,
        action: blocked ? null : select });
      continue;
    }
    const removable = flag(item.removable, 'Item removable');
    const remove = action(item.onRemove, 'Removal action');
    if (!blocked && selectable && select === null) throw new TypeError('Selectable item requires an action reference.');
    if (!blocked && removable && remove === null) throw new TypeError('Removable item requires an action reference.');
    rows[i] = Object.freeze({ item, key, selected: isSelected, selectable, removable,
      disabled: effectiveDisabled, readOnly: effectiveReadOnly, blocked,
      selectionAction: !blocked && selectable ? select : null,
      removalAction: !blocked && removable ? remove : null });
  }
  return Object.freeze(rows);
}

/**
 * Resolves controlled selection and independent removal policy for a collection.
 * @param {readonly object[]} items - Items with unique collection keys; all supplied rows are checked.
 * @param {object} [options] - Selection mode, selected keys and collection-wide policy.
 * @returns {readonly object[]} Frozen presentation rows in input order. Missing selected keys
 * are allowed; blocked or inapplicable actions are null. Native admission remains separate.
 * @throws {TypeError} If the snapshot is malformed or an unblocked selectable/removable row
 * lacks the corresponding action reference.
 */
function project(items, options = {}) {
  return projectRows(items, options, false);
}

/**
 * Projects activation-only action groups with the same collection-key and selection rules.
 * @internal Used by actionGroup.project; does not register or dispatch actions.
 * @param {readonly object[]} items - Indexed action-group records with unique keys.
 * @param {object} [options] - Controlled selection and group-wide policy.
 * @returns {readonly object[]} Frozen entries referencing the original items. An omitted onClick
 * makes a row read-only; a present reference remains available in selection mode none unless blocked.
 * @throws {TypeError} If any applicable item or selection field is invalid.
 */
export function projectActionGroup(items, options = {}) {
  return projectRows(items, options, true);
}

/** Controlled, read-side collection action policy; the native owner admits execution. */
export const collectionActions = Object.freeze({ project });
