/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { collectionActions } from './collection-actions.js';

/** Controlled action projection. Reuse the collection selection policy rather
 * than maintaining a second set of selected keys. An actionless item can be
 * displayed (including selected) but cannot acquire activation. */
function project(items, options = {}) {
  if (!Array.isArray(items)) throw new TypeError('Action group items must be an array.');
  const adapted = Array.from(items, item => {
    if (!item || typeof item !== 'object' || Array.isArray(item)) throw new TypeError('Invalid action group item.');
    return { id: item.id, disabled: item.disabled, readOnly: item.readOnly,
      onSelect: item.onClick, item };
  });
  // Missing action references are explicitly non-activating. Validate supplied
  // flags before replacing a missing action with read-only admission policy.
  for (const entry of adapted) {
    if (entry.readOnly !== undefined && typeof entry.readOnly !== 'boolean') {
      throw new TypeError('Item readOnly must be boolean.');
    }
    if (entry.onSelect === undefined) entry.readOnly = true;
  }
  const rows = collectionActions.project(adapted, options);
  return Object.freeze(rows.map(row => Object.freeze({ item: row.item.item, key: row.key,
    selected: row.selected, disabled: row.disabled, readOnly: row.readOnly, blocked: row.blocked,
    action: row.blocked ? null : row.item.onSelect })));
}

function extent(value, name, zero = false) {
  const n = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(n) || value < 0 || (!zero && n <= 0)) throw new TypeError('Invalid action group ' + name + '.');
  return n || 0;
}

/** Shared bounded legacy placement for existing raw-key groups. This is not
 * intrinsic measurement or a native flex-wrap implementation. Keep all action
 * roots siblings during reflow; native wrap must eventually replace this path. */
function fixedRows(entries, { width, height, minWidth, gap = 0, rowGap = gap,
  vertical = false, justified = false }, widthOf) {
  if (!Array.isArray(entries) || typeof widthOf !== 'function' || typeof vertical !== 'boolean' ||
      typeof justified !== 'boolean') throw new TypeError('Invalid action group layout.');
  width = extent(width, 'width');
  height = extent(height, 'height');
  minWidth = Math.min(width, extent(minWidth, 'minimum width'));
  gap = extent(gap, 'gap', true);
  rowGap = extent(rowGap, 'row gap', true);
  const rows = [];
  const capacity = Math.max(1, Math.min(entries.length || 1, Math.floor((width + gap) / (minWidth + gap))));
  let row = { items: [], width: 0, y: 0 };
  const finish = () => {
    rows.push(row);
    row = { items: [], width: 0, y: row.y + height + (vertical ? gap : rowGap) };
  };
  for (const entry of entries) {
    const w = vertical ? width : justified ? (width - gap * (capacity - 1)) / capacity :
      Math.min(width, Math.max(minWidth, extent(widthOf(entry.item), 'item width')));
    if (row.items.length && (vertical || (justified && row.items.length >= capacity) ||
        (!justified && row.width + gap + w > width) || row.width + gap >= width)) finish();
    const x = row.items.length ? row.width + gap : 0;
    const cellWidth = Math.min(w, width - x);
    if (cellWidth <= 0 || !Number.isFinite(cellWidth)) throw new RangeError('Invalid action group cell allocation.');
    row.items.push(Object.freeze({ entry, x, width: cellWidth }));
    row.width = x + row.items[row.items.length - 1].width;
  }
  if (row.items.length) finish();
  const totalHeight = rows.length ? rows[rows.length - 1].y + height : height;
  extent(totalHeight, 'total height');
  return Object.freeze({ width, height: totalHeight, rows: Object.freeze(rows.map(r =>
    Object.freeze({ ...r, items: Object.freeze(r.items) }))) });
}

export const actionGroup = Object.freeze({ project, fixedRows });
