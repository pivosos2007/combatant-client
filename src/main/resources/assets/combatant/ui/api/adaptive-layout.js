/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';
import { layout } from './layout.js';
import { gridAreas } from './grid-areas.js';
import { nativeDimension, compileSizeBounds, containsSize } from './layout-size.js';

const LIMIT = 256;
const NAME = /^[A-Za-z_][A-Za-z0-9_-]{0,127}$/;
const ROOT_FIELDS = ['display', 'flexDirection', 'gridTemplateColumns', 'gridTemplateRows'];
const ITEM_FIELDS = ['gridRow', 'gridColumn', 'rowSpan', 'columnSpan', 'position'];
const RULE_FIELDS = ['minWidth', 'maxWidth', 'minHeight', 'maxHeight', 'layout'];
const FLOW_ITEM = layout.gridItem({ row: 'auto', column: 'auto', rowSpan: 1, columnSpan: 1 });
const IN_FLOW = layout.position({ mode: 'flow' });
const ROOT_STYLE = Object.freeze({ display: 'flex', flexDirection: 'column' });

/** Read own data through the tracked proxy, rejecting scalar substitution. */
function data(value, key, label) {
  const descriptor = Object.getOwnPropertyDescriptor(value, key);
  if (!descriptor?.enumerable || !Object.hasOwn(descriptor, 'value')) {
    throw new TypeError(`${label} requires own enumerable data entries.`);
  }
  const observed = value[key], raw = descriptor.value;
  if ((raw === null || typeof raw !== 'object' || observed === null || typeof observed !== 'object') &&
      !Object.is(observed, raw)) throw new TypeError(`${label} has an inconsistent entry.`);
  return observed;
}

/** Copy a bounded field envelope; never execute ordinary accessors. */
function record(value, fields, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const keys = Reflect.ownKeys(value);
  if (keys.length > fields.length) throw new TypeError(`${label} has unknown fields.`);
  const copy = Object.create(null);
  for (const key of keys) {
    if (!fields.includes(key)) throw new TypeError(`Unknown ${label} field: ${String(key)}.`);
    copy[key] = data(value, key, label);
  }
  return copy;
}

function list(value, min, label) {
  if (!Array.isArray(value)) throw new TypeError(`${label} must be an array.`);
  const length = value.length;
  if (!Number.isSafeInteger(length) || length < min || length > LIMIT) {
    throw new RangeError(`${label} requires ${min}..${LIMIT} entries.`);
  }
  const result = new Array(length);
  for (let i = 0; i < length; i++) result[i] = data(value, String(i), label);
  return result;
}

/** Compile only admitted native flow and grid operations. No child measurement. */
function strategy(names, declaration) {
  const source = record(declaration, ['flow', 'grid'], 'Adaptive strategy');
  if (Object.keys(source).length !== 1) throw new TypeError('Adaptive strategy requires exactly one layout kind.');
  if (Object.hasOwn(source, 'flow')) {
    const flow = record(source.flow, ['direction', 'gap', 'align', 'justify'], 'Adaptive flow');
    return { container: layout.flow(flow), items: names.map(() => FLOW_ITEM) };
  }
  const grid = record(source.grid, ['matrix', 'profile'], 'Adaptive grid');
  const plan = gridAreas.define(grid.matrix, grid.profile);
  const declared = new Set(plan.names);
  if (declared.size !== names.length || names.some(name => !declared.has(name))) {
    throw new RangeError('Adaptive grid must contain exactly the declared child names.');
  }
  return { container: plan.container, items: names.map(name => plan.item(name)) };
}

function selectStrategy(names, base, rules) {
  const fallback = strategy(names, base);
  const captured = list(rules, 0, 'Adaptive layout rules');
  const bounds = new Float32Array(captured.length * 4);
  const alternatives = captured.map((entry, i) => {
    const rule = record(entry, RULE_FIELDS, 'Adaptive layout rule');
    bounds.set(compileSizeBounds(rule.minWidth, rule.maxWidth, rule.minHeight, rule.maxHeight, 'Adaptive layout rule'), i * 4);
    return strategy(names, rule.layout);
  });
  return (width, height) => {
    const w = nativeDimension(width, 'Available width'), h = nativeDimension(height, 'Available height');
    for (let i = 0; i < alternatives.length; i++) {
      if (containsSize(bounds, i * 4, w, h)) return alternatives[i];
    }
    return fallback;
  };
}

function captureStyle(node, fields) {
  return fields.map(field => node.style[field]);
}

function validateStyle(node, fields, expected) {
  for (let i = 0; i < fields.length; i++) {
    if (!Object.is(node.style[fields[i]], expected[i])) {
      throw new TypeError(`Adaptive layout owns ${fields[i]}.`);
    }
  }
}

function guardLayoutStyle(node, expected) {
  validateStyle(node, ROOT_FIELDS, expected.style);
}

function guardLayout(node, expected) {
  validateOwnedShell(node, expected.children);
  guardLayoutStyle(node, expected);
  for (let i = 0; i < node.children.length; i++) {
    const child = node.children[i];
    validateStyle(child, ITEM_FIELDS, expected.items[i]);
    revalidateOwnedComponent(child);
  }
}

/**
 * Define a single native panel with a fixed set and order of named direct children.
 * Select a precompiled flow/grid strategy from explicit logical available extents.
 * No wrappers, child measurement, implicit geometry observation or native reparenting.
 * The caller supplies normalized child roots with stable distinct keys and types on every render.
 * The component owns flow position and grid placement of those roots, not their inner layout.
 * @param {string} id - Semantic component identity.
 * @param {readonly string[]} names - 1..256 unique names in stable tree/focus order.
 * @param {object} base - Fallback native flow or named grid declaration.
 * @param {readonly object[]} [rules=[]] - First-match half-open size rules, max 256.
 * @returns {Function} Semantic component accepting key, availableWidth/Height and exact named items.
 * @throws {TypeError|RangeError} On invalid declarations, snapshots or conflicting modifiers.
 */
function define(id, names, base, rules = []) {
  const ordered = list(names, 1, 'Adaptive child names');
  const seen = new Set();
  for (const name of ordered) {
    if (typeof name !== 'string' || !NAME.test(name) || seen.has(name)) {
      throw new TypeError('Adaptive child names must be distinct area identifiers.');
    }
    seen.add(name);
  }
  const select = selectStrategy(ordered, base, rules);
  return ui.component(id, {}, (props, scope) => {
    if (!scope.localKey.trim()) throw new TypeError('Adaptive layout requires a stable nonblank key.');
    if (scope.children.length || Object.keys(scope.slots).length) throw new TypeError('Adaptive layout owns its named children.');
    const selected = select(props.availableWidth, props.availableHeight);
    const items = record(props.items, ordered, 'Adaptive items');
    if (Object.keys(items).length !== ordered.length) throw new TypeError('Adaptive layout requires every named child.');
    const keys = new Set();
    const children = ordered.map((name, i) => {
      const child = items[name];
      if (child === null || typeof child !== 'object' || typeof child.key !== 'string' ||
          !child.key.trim() || keys.has(child.key)) {
        throw new TypeError('Adaptive children require distinct nonblank root keys.');
      }
      keys.add(child.key);
      // Always lower on the supplied original root. Flow resets explicit grid placement;
      // both strategies own relative participation so absolute children cannot bypass the plan.
      return ui.modify(child, IN_FLOW, selected.items[i]);
    });
    const root = ui.modify(ui.panel({ key: scope.key, class: props.class,
      style: ui.style(props.style, ROOT_STYLE), interactive: false, pointerEvents: 'none', children }), selected.container);
    const expected = { children: captureOwnedChildren(root.children), style: captureStyle(root, ROOT_FIELDS),
      items: root.children.map(child => captureStyle(child, ITEM_FIELDS)) };
    return guardComponentRoot(root, guardLayout, expected, guardLayoutStyle);
  });
}

/** Explicit adaptive composition over native layout, with stable named direct roots. */
export const adaptiveLayout = Object.freeze({ define });
