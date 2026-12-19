/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { collection } from './collection.js';

// The window budget matches UiVirtualViewport.MAX_WINDOW_ITEMS. This is a
// publication boundary, not a limit on the native source or its section count.
const MAX_WINDOW = 8192, MAX_KINDS = 64;
const ROW_FIELDS = ['key', 'section', 'kind', 'data'];
const PROP_FIELDS = ['key', 'items', 'context', 'class', 'style', 'scrollbar', 'wheelStep',
  'smoothScroll', 'children', 'slots', 'modifiers'];
const own = (value, key) => Object.hasOwn(value, key);

/** Checks an own enumerable data-record envelope without calling authored getters. */
function descriptors(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const fields = Object.getOwnPropertyDescriptors(value);
  for (const name of Reflect.ownKeys(fields)) {
    const field = fields[name];
    if (typeof name !== 'string' || !name.trim() || !field.enumerable || !own(field, 'value')) {
      throw new TypeError(`${label} requires enumerable string data fields.`);
    }
  }
  return fields;
}

/** Reads through the input for tracked host snapshots. Scalars must agree with
 * the checked descriptor; object payloads may be path-specific tracking proxies. */
function observe(value, key, field) {
  const actual = Reflect.get(value, key);
  const expected = field.value;
  if (expected !== null && typeof expected === 'object') {
    if (actual === null || typeof actual !== 'object' || Array.isArray(actual) !== Array.isArray(expected)) {
      throw new TypeError(`Inconsistent virtual section field: ${key}`);
    }
  } else if (!Object.is(actual, expected)) {
    throw new TypeError(`Inconsistent virtual section field: ${key}`);
  }
  return actual;
}

/** Captures the complete current window before any presentation callback runs.
 * Only envelope metadata is copied; data is borrowed for this evaluation. No
 * section expansion, sorting, synthetic keys, offscreen lookup or extent index. */
function prepareWindow(items, templates) {
  if (!Array.isArray(items)) throw new TypeError('Virtual sections require a projected array.');
  const length = items.length;
  if (!Number.isSafeInteger(length) || length < 0 || length > MAX_WINDOW) {
    throw new RangeError('Virtual section window exceeds the native limit.');
  }
  const rows = new Array(length), seen = new Set();
  for (let i = 0; i < length; i++) {
    const slot = Object.getOwnPropertyDescriptor(items, String(i));
    if (!slot?.enumerable || !own(slot, 'value')) throw new TypeError('Virtual section window must be dense data.');
    const item = observe(items, String(i), slot);
    const fields = descriptors(item, 'Virtual section row');
    if (Reflect.ownKeys(fields).length !== ROW_FIELDS.length || ROW_FIELDS.some(name => !own(fields, name))) {
      throw new TypeError('Virtual section row requires key, section, kind and data.');
    }
    const key = observe(item, 'key', fields.key), section = observe(item, 'section', fields.section);
    const kind = observe(item, 'kind', fields.kind);
    if (!collection.isKey(key) || !collection.isKey(section)) throw new TypeError('Invalid virtual section key.');
    if (seen.has(key)) throw new TypeError('Duplicate virtual section row key.');
    if (typeof kind !== 'string' || !templates.has(kind)) throw new TypeError('Unknown virtual section row kind.');
    seen.add(key);
    rows[i] = Object.freeze({ key, section, kind, data: observe(item, 'data', fields.data) });
  }
  return rows;
}

/** Compiles heterogeneous row presentations for one existing native virtual owner.
 * @param {string} id - The exact ID used by collection.virtualKey on the native source.
 * @param {'x'|'y'} axis - Native scroll axis; all rows share it.
 * @param {object} renderers - 1..64 own named pure row presentations, copied once.
 * @returns {function} Viewport authoring function accepting the native ordered window.
 * Rows use globally unique owner keys across all section/kind values. Sections are
 * descriptive only; a window may start or end inside any section. No synthetic
 * header/footer, sticky behavior, navigation admission or generation ACK is created.
 * An incompatible kind change must receive a new owner key; this stateless helper
 * cannot check continuity with an earlier native snapshot.
 * @throws {TypeError} For invalid renderer declarations, rows, or viewport props.
 * @throws {RangeError} For a renderer or window budget violation.
 */
function define(id, axis, renderers) {
  const fields = descriptors(renderers, 'Virtual section presentations');
  const names = Object.keys(fields);
  if (names.length < 1 || names.length > MAX_KINDS) throw new RangeError('Virtual section presentation count outside [1,64].');
  const templates = new Map();
  for (const name of names) {
    const render = observe(renderers, name, fields[name]);
    if (typeof render !== 'function') throw new TypeError('Virtual section presentation must be a function.');
    templates.set(name, render);
  }
  const Viewport = collection.virtual(id, axis, row => row.key,
    (row, _key, context) => templates.get(row.kind)(row, context));
  return function virtualSectionViewport(props) {
    const fields = descriptors(props, 'Virtual section viewport props');
    const snapshot = Object.create(null);
    for (const name of Object.keys(fields)) {
      if (!PROP_FIELDS.includes(name)) throw new TypeError(`Unknown virtual section viewport field: ${name}`);
      snapshot[name] = observe(props, name, fields[name]);
    }
    snapshot.items = prepareWindow(snapshot.items, templates);
    // Delegate the exact viewport identity, row key encoding, locked styles,
    // structural guards and all native window mechanics to collection.virtual.
    return Viewport(snapshot);
  };
}

/** Heterogeneous presentation over a single authoritative virtual window. */
export const virtualSections = Object.freeze({ define });
