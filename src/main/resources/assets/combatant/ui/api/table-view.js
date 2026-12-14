/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { collection } from './collection.js';
import { actionGroup } from './action-group.js';

function positive(value, name) {
  const n = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(n) || n <= 0) throw new TypeError(name + ' must be a positive native float.');
  return n;
}
function nonnegative(value, name) {
  if (value === 0) return 0;
  return positive(value, name);
}
function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(name + ' must be boolean.');
  return value;
}
function action(value) {
  if (value === undefined) return null;
  if (typeof value !== 'string' || !value.trim()) throw new TypeError('Expected a registered table action reference.');
  return value;
}

/** One detached width plan for header and body. Weighted allocation is an
 * explicit presentation choice, not a second intrinsic/native layout solver. */
function columns(items, { width, leadingWidth = 0, sort = null, disabled = false, readOnly = false }) {
  width = positive(width, 'Table width');
  leadingWidth = nonnegative(leadingWidth, 'Leading width');
  flag(disabled, 'disabled'); flag(readOnly, 'readOnly');
  if (!Array.isArray(items) || !items.length || leadingWidth >= width) throw new TypeError('Invalid table tracks.');
  const seen = new Set();
  let maxWeight = 0;
  for (const item of items) {
    if (!item || typeof item !== 'object' || Array.isArray(item) || !collection.isKey(item.id) || seen.has(item.id)) {
      throw new TypeError('Invalid or duplicate table column key.');
    }
    seen.add(item.id);
    maxWeight = Math.max(maxWeight, positive(item.weight ?? 1, 'Column weight'));
    if (item.sortable !== undefined) flag(item.sortable, 'sortable');
    action(item.onSort);
  }
  if (sort !== null && (!sort || typeof sort !== 'object' || Array.isArray(sort) ||
      !seen.has(sort.column) || !['asc', 'desc'].includes(sort.direction) ||
      !items.some(item => item.id === sort.column && item.sortable === true))) {
    throw new TypeError('Invalid committed table sort.');
  }
  // Scale first to avoid overflow in the sum of weights. A track that cannot
  // survive native precision is rejected, never silently replaced by zero.
  const weights = items.map(item => positive(item.weight ?? 1, 'Column weight') / maxWeight);
  const total = weights.reduce((sum, weight) => sum + weight, 0);
  const available = width - leadingWidth;
  const tracks = items.map((item, index) => {
    const active = sort !== null && sort.column === item.id;
    const sortable = item.sortable === true;
    const ref = action(item.onSort);
    return Object.freeze({ item, key: item.id, width: positive(available * weights[index] / total, 'Column width'),
      sortable, direction: active ? sort.direction : null, action: sortable && !disabled && !readOnly ? ref : null });
  });
  return Object.freeze({ width, leadingWidth, tracks: Object.freeze(tracks),
    widths: Object.freeze(tracks.map(track => track.width)) });
}

/** Selection is relative to the supplied scope, not the global set of selected
 * keys. Only rows with admitted presentation actions count toward select-all.
 * A virtual window must never be treated as an entire source selection scope. */
function rows(items, { selectionMode = 'none', selectedKeys = [], disabled = false, readOnly = false,
  scope = 'window', onSelectAll } = {}) {
  if (scope !== 'window' && scope !== 'complete') throw new TypeError('Invalid table selection scope.');
  const ref = action(onSelectAll);
  const projected = actionGroup.project(items, { selectionMode, selectedKeys, disabled, readOnly });
  const entries = selectionMode === 'none' ? Object.freeze(projected.map(entry =>
    Object.freeze({ ...entry, blocked: true, action: null }))) : projected;
  // Group locking changes admission, not the displayed committed selection.
  const eligible = selectionMode === 'none' ? [] : entries.filter(({ item }) =>
    item.disabled !== true && item.readOnly !== true && item.onClick !== undefined);
  const selected = eligible.reduce((count, entry) => count + Number(entry.selected), 0);
  const state = selected === 0 ? 'none' : selected === eligible.length ? 'all' : 'mixed';
  const canSelectAll = scope === 'complete' && selectionMode === 'multiple' && !disabled && !readOnly && eligible.length > 0 && ref !== null;
  return Object.freeze({ entries, summary: Object.freeze({ scope, eligible: eligible.length, selected, state,
    action: canSelectAll ? ref : null }) });
}

function rootKey(value) {
  if (typeof value !== 'string' || !value.trim()) throw new TypeError('Virtual table frame requires stable keys.');
  return value;
}

/** Compose the existing native virtual table. One width snapshot and one
 * horizontal native scroll owner; no JS scroll synchronization or row index.
 * A1 must still attach and publish the authoritative source to Body. */
function virtualFrame(table, { key, contentKey = 'content', headerKey = 'header', bodyKey = 'body',
  viewportWidth, viewportHeight, headerHeight = 0, widths, items, context,
  scrollbar = false, smoothScroll = false }) {
  rootKey(key); rootKey(contentKey); rootKey(headerKey); rootKey(bodyKey);
  viewportWidth = positive(viewportWidth, 'Viewport width');
  viewportHeight = positive(viewportHeight, 'Viewport height');
  headerHeight = nonnegative(headerHeight, 'Header height');
  flag(scrollbar, 'scrollbar'); flag(smoothScroll, 'smoothScroll');
  if (!table || typeof table.Body !== 'function' || typeof table.contentWidthFor !== 'function' ||
      (table.Header !== null && typeof table.Header !== 'function') || !Array.isArray(items) ||
      (table.Header === null ? headerHeight !== 0 : headerHeight <= 0 || headerHeight >= viewportHeight)) {
    throw new TypeError('Invalid virtual table frame.');
  }
  if (widths !== undefined && !Array.isArray(widths)) throw new TypeError('Invalid table width snapshot.');
  // Preserve holes so the native table's exact width validator rejects them.
  const snapshot = widths === undefined ? undefined : Object.freeze(widths.slice());
  const contentWidth = Math.max(viewportWidth, snapshot === undefined ? table.contentWidth : table.contentWidthFor(snapshot));
  positive(contentWidth, 'Table content width');
  const header = table.Header === null ? null : table.Header({ key: headerKey, widths: snapshot, height: headerHeight, context });
  const body = table.Body({ key: bodyKey, items, widths: snapshot, context,
    style: { width: contentWidth, height: positive(viewportHeight - headerHeight, 'Body height'), flexGrow: 0, flexShrink: 0 },
    scrollbar, smoothScroll });
  return ui.scroll({ key, interactive: true, pointerEvents: 'auto', scrollbar, smoothScroll,
    style: { width: viewportWidth, height: viewportHeight, display: 'flex', flexDirection: 'row',
      alignItems: 'start', justifyContent: 'start', overflow: 'scroll-x', clip: true, gap: 0 },
    children: ui.column({ key: contentKey, interactive: false, pointerEvents: 'none',
      style: { width: contentWidth, height: viewportHeight, display: 'flex', flexDirection: 'column',
        alignItems: 'stretch', justifyContent: 'start', flexGrow: 0, flexShrink: 0, gap: 0 },
      children: [header, body] }) });
}

export const tableView = Object.freeze({ columns, rows, virtualFrame });
