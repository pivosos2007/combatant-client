/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { readKeySet } from './collection.js';
import { actionGroup } from './action-group.js';
import { navigationRoute } from './navigation-route.js';

/** Read-side projection of a complete eager tree. Reuse hierarchy validation,
 * then apply the explicit expanded-key snapshot rather than item.expanded.
 * Selection and disclosure own different action references. No retained index,
 * key loop, action dispatch, or viewport/window ownership in this projection. */
function tree(items, options = {}) {
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Tree view options must be a plain object.');
  }
  for (const key of Reflect.ownKeys(options)) {
    if (!['expandedKeys', 'selected', 'disabled', 'readOnly', 'selectAction', 'toggleAction'].includes(key)) {
      throw new TypeError('Unknown tree view option.');
    }
  }
  const { expandedKeys = [], selected = null, disabled = false, readOnly = false,
    selectAction = item => item.onClick, toggleAction = item => item.onToggle } = options;
  if (typeof selectAction !== 'function' || typeof toggleAction !== 'function') {
    throw new TypeError('Tree view action providers must be functions.');
  }
  const expanded = readKeySet(expandedKeys, 'expanded tree view keys');
  const hierarchy = navigationRoute.hierarchy(items, { selected, disabled, readOnly });
  // Tree rows are selectable data, not passive navigation section headings.
  if (hierarchy.some(row => row.heading)) throw new TypeError('Tree view does not admit section headings.');
  const selectItems = hierarchy.map(({ item, key }) => ({ id: key, disabled: item.disabled,
    readOnly: item.readOnly, onClick: selectAction(item, key) }));
  const toggleItems = hierarchy.filter(row => row.expandable).map(({ item, key }) => ({ id: key,
    disabled: item.disabled, readOnly: item.readOnly, onClick: toggleAction(item, key) }));
  const selection = actionGroup.project(selectItems, { selectionMode: 'single',
    selectedKeys: selected === null ? [] : [selected], disabled, readOnly });
  const toggles = actionGroup.project(toggleItems, { disabled, readOnly });
  const childVisibility = [];
  let toggleIndex = 0;
  return Object.freeze(hierarchy.map((row, i) => {
    const { item, key, depth, expandable } = row;
    const open = expandable && expanded.has(key);
    const visible = depth === 0 || childVisibility[depth - 1];
    childVisibility[depth] = visible && open;
    childVisibility.length = depth + 1;
    const sel = selection[i];
    const toggle = expandable ? toggles[toggleIndex++] : null;
    return Object.freeze({ item, key, depth, expandable, open, visible,
      selected: sel.selected, selectBlocked: sel.blocked, selectAction: sel.action,
      toggleBlocked: toggle === null || toggle.blocked, toggleAction: toggle === null ? null : toggle.action });
  }));
}

export const collectionView = Object.freeze({ tree });
