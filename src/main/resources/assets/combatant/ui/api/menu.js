/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { collection } from './collection.js';
import { actionGroup } from './action-group.js';
import { portal } from './portal.js';

/** A detached menu snapshot. Focus is a published cursor, not selection or
 * authority to activate. Structural rows never participate in activation. */
function project(items, options = {}) {
  if (!Array.isArray(items)) throw new TypeError('Menu items must be an array.');
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Menu options must be a plain object.');
  }
  for (const key of Reflect.ownKeys(options)) {
    if (!['selectionMode', 'selectedKeys', 'disabled', 'readOnly', 'focusKey'].includes(key)) {
      throw new TypeError('Unknown menu option.');
    }
  }
  const { selectionMode = 'none', selectedKeys = [], disabled = false, readOnly = false, focusKey = null } = options;
  if (focusKey !== null && !collection.isKey(focusKey)) throw new TypeError('Invalid menu focus key.');
  const seen = new Set(), structural = new Set(), actions = [];
  for (const item of items) {
    if (!item || typeof item !== 'object' || Array.isArray(item) || !collection.isKey(item.id) || seen.has(item.id)) {
      throw new TypeError('Invalid or duplicate menu item key.');
    }
    seen.add(item.id);
    const kind = item.type === undefined ? 'item' : item.type;
    if (kind === 'item') actions.push(item);
    else if (kind === 'header' || kind === 'separator') {
      if (item.onClick !== undefined || item.disabled !== undefined || item.readOnly !== undefined) {
        throw new TypeError('Structural menu rows cannot declare activation policy.');
      }
      structural.add(item.id);
    } else throw new TypeError('Unknown menu item type.');
  }
  const entries = actionGroup.project(actions, { selectionMode, selectedKeys, disabled, readOnly });
  if (selectedKeys.some(key => structural.has(key))) throw new TypeError('Structural menu row cannot be selected.');
  let offset = 0;
  const rows = items.map(item => {
    if (structural.has(item.id)) return Object.freeze({ kind: item.type, item, key: item.id,
      selected: false, focused: false, disabled: false, readOnly: false, blocked: true, action: null });
    const entry = entries[offset++];
    return Object.freeze({ ...entry, kind: 'item', focused: !entry.blocked && focusKey === entry.key });
  });
  return Object.freeze(rows);
}

/** The owner must use this detached declaration for an explicit opening edge.
 * No anchor acquisition, positioning, dismissal or submenu stack exists in JS.
 * The current native contract accepts a rectangular anchor, not a cursor point. */
function opening(width, height, options = {}) {
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Menu opening options must be a plain record.');
  }
  const descriptors = Object.getOwnPropertyDescriptors(options);
  const snapshot = Object.create(null);
  for (const key of Reflect.ownKeys(descriptors)) {
    const descriptor = descriptors[key];
    if (key === 'mode' || key === 'width' || key === 'height' || !descriptor.enumerable || !Object.hasOwn(descriptor, 'value')) {
      throw new TypeError('Menu opening owns mode and dimensions and accepts only data fields.');
    }
    snapshot[key] = descriptor.value;
  }
  snapshot.width = width;
  snapshot.height = height;
  snapshot.mode = 'non-modal';
  const declaration = portal.opening(snapshot);
  for (const key of Reflect.ownKeys(descriptors)) {
    if (!Object.is(Reflect.get(options, key), descriptors[key].value)) {
      throw new TypeError('Inconsistent menu opening field: ' + String(key));
    }
  }
  return declaration;
}

export const menu = Object.freeze({ project, opening });
