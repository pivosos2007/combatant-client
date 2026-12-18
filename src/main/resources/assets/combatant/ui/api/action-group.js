/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { projectActionGroup } from './collection-actions.js';

/**
 * Converts a logical extent to native binary32 precision.
 * @param {number} value - Logical UI units.
 * @param {string} name - Diagnostic field name.
 * @param {boolean} [zero=false] - Whether a zero extent is admissible.
 * @returns {number} Finite rounded extent with signed zero normalized to positive zero.
 * @throws {TypeError} If negative, nonfinite after rounding, or zero when a positive extent is required.
 */
function extent(value, name, zero = false) {
  const n = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(n) || value < 0 || (!zero && n <= 0)) throw new TypeError('Invalid action group ' + name + '.');
  return n || 0;
}

/**
 * Computes fixed-height rows in logical UI units for caller-positioned sibling action roots.
 * This compatibility layout does not measure native content, create nodes or own scroll state.
 * Vertical mode uses one full-width cell per row and gap between rows; justified horizontal
 * mode uses equal widths based on the calculated capacity, including the final partial row.
 *
 * @param {readonly object[]} entries - Projected entries in display order; the caller must keep
 * the array and entries stable during width callbacks.
 * @param {object} layout - Positive width, height and minWidth; nonnegative gap/rowGap; optional
 * boolean vertical and justified flags. Extents are validated in native float precision.
 * @param {function(object):number} widthOf - Preferred positive logical width of each item;
 * invoked only for non-vertical, non-justified placement.
 * @returns {object} Frozen rows and cells retaining entry references, with row-relative x and
 * group-relative y offsets. An empty group reserves one row height; no trailing gap is included.
 * @throws {TypeError} If layout flags, inputs or extents are invalid.
 * @throws {RangeError} If a finite positive cell cannot be allocated.
 */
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

/** Controlled action-group projection and fixed-size compatibility placement. */
export const actionGroup = Object.freeze({ project: projectActionGroup, fixedRows });
