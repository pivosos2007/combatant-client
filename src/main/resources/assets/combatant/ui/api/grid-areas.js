/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { layout } from './layout.js';
import { nativeDimension, compileSizeBounds, containsSize } from './layout-size.js';

const MAX_AXIS = 256;
const MAX_RULES = 256;
const AREA_NAME = /^[A-Za-z_][A-Za-z0-9_-]{0,127}$/;
const PROFILE_FIELDS = ['columns', 'rows', 'gap', 'align', 'justify'];
const RULE_FIELDS = ['minWidth', 'maxWidth', 'minHeight', 'maxHeight', 'plan'];
const PLANS = new WeakSet();
const EMPTY = Object.freeze({});

// Validate descriptors before reading through a potentially tracked input proxy.
function data(value, key, label) {
  const descriptor = Object.getOwnPropertyDescriptor(value, key);
  if (!descriptor?.enumerable || !Object.hasOwn(descriptor, 'value')) {
    throw new TypeError(`${label} requires own enumerable data entries.`);
  }
  const observed = value[key], raw = descriptor.value;
  if ((raw === null || typeof raw !== 'object') && !Object.is(observed, raw)) {
    throw new TypeError(`${label} has an inconsistent entry: ${String(key)}.`);
  }
  return observed;
}

function record(value, fields, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const keys = Reflect.ownKeys(value);
  if (keys.length > fields.length) throw new TypeError(`${label} has unknown fields.`);
  const result = Object.create(null);
  for (const key of keys) {
    if (!fields.includes(key)) throw new TypeError(`Unknown ${label} field: ${String(key)}.`);
    result[key] = data(value, key, label);
  }
  return result;
}

function list(value, limit, label) {
  if (!Array.isArray(value)) throw new TypeError(`${label} must be an array.`);
  const length = value.length;
  if (!Number.isSafeInteger(length) || length < 1 || length > limit) {
    throw new RangeError(`${label} requires 1..${limit} entries.`);
  }
  const result = new Array(length);
  for (let i = 0; i < length; i++) result[i] = data(value, String(i), label);
  return result;
}

/** Canonicalize through the existing bounded native grid track grammar. */
function tracks(value, count, fallback, label) {
  if (value === undefined) return layout.track.repeat(count, fallback);
  const segments = Array.isArray(value) ? list(value, count, label) : [value];
  if (!Array.isArray(value) && typeof value !== 'string') {
    throw new TypeError(`${label} requires a track template.`);
  }
  const result = layout.track.repeat(1, ...segments);
  if (result.split(' ').length !== count) {
    throw new RangeError(`${label} must contain exactly ${count} tracks.`);
  }
  return result;
}

/**
 * Compile a rectangular named-area matrix into existing native grid modifiers.
 * A dot denotes an unnamed cell, and every named area must form one filled rectangle.
 * The result contains no child nodes or measured coordinates; it can be reused across
 * components. The caller applies each item modifier to its intended direct grid child.
 * @param {readonly (readonly string[])[]} matrix - 1..256 dense rows and columns.
 * @param {object} [profile] - Explicit tracks matching the matrix, plus native grid options.
 * @returns {object} Immutable plan with a container modifier and cached named item modifiers.
 * @throws {TypeError|RangeError} For malformed matrices, nonrectangular names or invalid tracks.
 */
function define(matrix, profile = EMPTY) {
  const rows = list(matrix, MAX_AXIS, 'Grid area matrix');
  const bounds = new Map();
  let columnCount = 0;
  for (let y = 0; y < rows.length; y++) {
    const row = list(rows[y], MAX_AXIS, `Grid area row ${y}`);
    if (y === 0) columnCount = row.length;
    else if (row.length !== columnCount) throw new RangeError('Grid area rows must have equal lengths.');
    for (let x = 0; x < row.length; x++) {
      const name = row[x];
      if (name === '.') continue;
      if (typeof name !== 'string' || !AREA_NAME.test(name)) throw new TypeError('Invalid grid area name.');
      const area = bounds.get(name);
      if (area === undefined) bounds.set(name, { left: x, right: x, top: y, bottom: y, count: 1 });
      else {
        area.left = Math.min(area.left, x);
        area.right = Math.max(area.right, x);
        area.bottom = y;
        area.count++;
      }
    }
  }
  if (!bounds.size) throw new TypeError('Grid area matrix must declare a named area.');
  const items = new Map();
  for (const [name, area] of bounds) {
    const rowSpan = area.bottom - area.top + 1, columnSpan = area.right - area.left + 1;
    if (area.count !== rowSpan * columnSpan) throw new RangeError(`Grid area '${name}' is not a filled rectangle.`);
    items.set(name, layout.gridItem({ row: area.top, column: area.left, rowSpan, columnSpan }));
  }
  const options = record(profile, PROFILE_FIELDS, 'Grid area profile');
  const container = layout.grid({ ...options,
    columns: tracks(options.columns, columnCount, '1fr', 'Grid area columns'),
    rows: tracks(options.rows, rows.length, 'auto', 'Grid area rows') });
  const plan = Object.freeze({ names: Object.freeze([...items.keys()]), rowCount: rows.length, columnCount, container,
    item(name) {
      const modifier = items.get(name);
      if (modifier === undefined) throw new RangeError(`Unknown grid area: ${String(name)}.`);
      return modifier;
    } });
  PLANS.add(plan);
  return plan;
}

/**
 * Select a precompiled area plan using the same native-precision size intervals as layout.adaptive.
 * Every alternate must declare exactly the same named areas; coordinates and tracks may differ.
 * Selection is first-match in declaration order. No measurement, subscription or reconciliation
 * takes place here. Use the same authored children and keys with the selected plan.
 * @param {object} base - Validated plan used when no rule matches.
 * @param {readonly object[]} rules - Up to 256 bounded size predicates and alternate plans.
 * @returns {Function} Selector returning one original immutable plan.
 * @throws {TypeError|RangeError} For foreign plans, different names or invalid size intervals.
 */
function adaptive(base, rules) {
  if (!PLANS.has(base)) throw new TypeError('Expected a grid area plan from this module.');
  if (!Array.isArray(rules)) throw new TypeError('Grid area rules must be an array.');
  const count = rules.length;
  if (!Number.isSafeInteger(count) || count < 0 || count > MAX_RULES) throw new RangeError('Too many grid area rules.');
  const captured = count ? list(rules, MAX_RULES, 'Grid area rules') : [];
  const bounds = new Float32Array(count * 4), plans = new Array(count);
  const names = new Set(base.names);
  for (let i = 0; i < count; i++) {
    const rule = record(captured[i], RULE_FIELDS, 'Grid area rule');
    const plan = rule.plan;
    if (!PLANS.has(plan)) throw new TypeError('Expected a grid area plan from this module.');
    if (names.size !== plan.names.length || plan.names.some(name => !names.has(name))) {
      throw new RangeError('Adaptive grid area plans must declare the same names.');
    }
    bounds.set(compileSizeBounds(rule.minWidth, rule.maxWidth, rule.minHeight, rule.maxHeight, 'Grid area rule'), i * 4);
    plans[i] = plan;
  }
  return (availableWidth, availableHeight) => {
    const width = nativeDimension(availableWidth, 'Available width');
    const height = nativeDimension(availableHeight, 'Available height');
    for (let i = 0; i < count; i++) {
      if (containsSize(bounds, i * 4, width, height)) return plans[i];
    }
    return base;
  };
}

/** Named-area authoring over native grid placement, not a second layout engine. */
export const gridAreas = Object.freeze({ define, adaptive });
