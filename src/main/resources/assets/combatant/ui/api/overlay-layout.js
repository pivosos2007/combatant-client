/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';

const MAX_LAYERS = 32;
const EDGES = ['left', 'top', 'right', 'bottom'];
const HORIZONTAL = new Set(['start', 'center', 'end', 'stretch']);
const VERTICAL = new Set(['start', 'center', 'end']);
const RELATIVE = ui.styleModifier({ position: 'relative' });
const own = (value, key) => Object.hasOwn(value, key);

/** Validates the data envelope before reading observed values. Captures tracked
 * scalar fields through the original record; accessors and inconsistent reads reject. */
function snapshot(value, allowed, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const result = Object.create(null);
  for (const key of Reflect.ownKeys(value)) {
    const descriptor = Object.getOwnPropertyDescriptor(value, key);
    if (!allowed.includes(key) || !descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`Invalid ${label} field: ${String(key)}.`);
    }
    const observed = value[key];
    if (!Object.is(observed, descriptor.value)) throw new TypeError(`Inconsistent ${label} field: ${key}.`);
    result[key] = observed;
  }
  return result;
}

/** Native logical inset. Negative values are not admitted by this overlay contract. */
function inset(value) {
  const n = typeof value === 'number' && value >= 0 ? Math.fround(value) : NaN;
  if (!Number.isFinite(n)) throw new TypeError('Overlay inset must be a nonnegative finite native float.');
  return n || 0;
}

/** Compiles one absolute STACK shell over the parent's inner allocation. Native
 * paired anchors and STACK alignment determine placement; no JS measurement. */
function compileLayer(value) {
  const layer = snapshot(value, ['name', 'horizontal', 'vertical', 'insets'], 'overlay layer');
  const { name, horizontal = 'start', vertical = 'start' } = layer;
  if (typeof name !== 'string' || !name.trim() || name.length > 128 || name === 'content' ||
      !HORIZONTAL.has(horizontal) || !VERTICAL.has(vertical)) {
    throw new TypeError('Invalid overlay name or alignment.');
  }
  const bounds = layer.insets === undefined ? {} : snapshot(layer.insets, EDGES, 'overlay insets');
  const style = { position: 'absolute', alignItems: horizontal, justifyContent: vertical };
  for (const edge of EDGES) style[edge] = own(bounds, edge) ? inset(bounds[edge]) : 0;
  return Object.freeze({ name, key: '@overlay:' + name, style: Object.freeze(ui.style(style)) });
}

/** Content is an existing normalized, stable-key root, not an arbitrary child list.
 * Explicitly fixes flow participation so a class cannot make this root absolute.
 * Existing component guards and identity are retained by the shared modifier path. */
function flowChild(node) {
  if (node === null || typeof node !== 'object' || typeof node.key !== 'string' || !node.key.trim()) {
    throw new TypeError('Overlay content requires one normalized node with a stable key.');
  }
  if (node.style?.position === 'absolute') throw new TypeError('Overlay content must participate in flow.');
  return ui.modify(node, RELATIVE);
}

/** Root must remain a native STACK, not a row, column, grid or scroll owner.
 * Normal layout constraints, placement, paint and clipping remain authorable. */
function guardStackStyle(node) {
  const s = node.style;
  if (s.display != null || s.flexDirection != null ||
      (s.gridTemplateColumns != null && s.gridTemplateColumns !== 'none') ||
      (s.gridTemplateRows != null && s.gridTemplateRows !== 'none') ||
      (s.overflow != null && s.overflow !== 'visible' && s.overflow !== 'hidden')) {
    throw new TypeError('Overlay root must preserve native stack layout.');
  }
}

function guardFlow(node) {
  if (node.style.position !== 'relative') throw new TypeError('Overlay child must preserve flow participation.');
  revalidateOwnedComponent(node);
}

/** Verifies structural ownership after custom modifiers, including layer shells.
 * Content may own independent input; shells may not acquire input or actions. */
function guardRoot(node, expected) {
  guardStackStyle(node);
  if (node.class !== expected.className) throw new TypeError('Overlay root cannot change class.');
  validateOwnedShell(node, expected.children);
  for (let i = 0; i < node.children.length; i++) {
    const child = node.children[i], layer = expected.layers[i];
    if (layer === null) { guardFlow(child); continue; }
    if (child.style !== layer.style || child.class !== layer.className) {
      throw new TypeError('Overlay layer must preserve its compiled geometry.');
    }
    validateOwnedShell(child, layer.children);
    for (const content of child.children) guardFlow(content);
  }
}

/**
 * Defines an ordered native STACK composition. Exactly one 'content' entry is
 * in normal flow; each other declared layer is an explicit absolute STACK over
 * the root's allocated inner box, inset and aligned by native layout. Layer
 * declaration order is stable sibling order, not a z-index or stacking context.
 * Null layer content leaves its shell mounted. The primary content is required.
 * @param {string} id Semantic component ID; keep local invocation keys stable.
 * @param {readonly (string|object)[]} declarations 1..32 dense data entries,
 * exactly one literal 'content' and unique layer names. Cold compile once.
 * @returns {function} Semantic component accepting an exact named node map.
 * @throws {TypeError|RangeError} For invalid declarations, item maps, geometry,
 * root layout conflicts or structural modifier changes.
 */
function define(id, declarations) {
  if (typeof id !== 'string' || !id.trim()) throw new TypeError('Overlay ID must be nonblank.');
  if (!Array.isArray(declarations) || declarations.length < 1 || declarations.length > MAX_LAYERS) {
    throw new RangeError('Overlay requires 1..32 declared layers.');
  }
  const names = [], layers = [], seen = new Set();
  for (let i = 0; i < declarations.length; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(declarations, String(i));
    if (!descriptor?.enumerable || !own(descriptor, 'value')) throw new TypeError('Overlay requires dense data entries.');
    const value = descriptor.value;
    const layer = value === 'content' ? null : compileLayer(value);
    const name = layer === null ? 'content' : layer.name;
    if (seen.has(name)) throw new TypeError('Duplicate overlay layer: ' + name);
    seen.add(name); names.push(name); layers.push(layer);
  }
  if (!seen.has('content')) throw new TypeError('Overlay requires exactly one content entry.');
  return ui.component(id, {}, (props, scope) => {
    if (!scope.localKey.trim() || scope.children.length || Object.keys(scope.slots).length || props.class !== undefined) {
      throw new TypeError('Overlay requires a stable key and owns its named children; use inline root styles.');
    }
    if (props.style !== undefined && (props.style === null || typeof props.style !== 'object' ||
        (Object.getPrototypeOf(props.style) !== Object.prototype && Object.getPrototypeOf(props.style) !== null))) {
      throw new TypeError('Overlay root style must be a plain record.');
    }
    const items = snapshot(props.items, names, 'overlay items');
    if (Object.keys(items).length !== names.length) throw new TypeError('Overlay requires every named item.');
    const children = [], expectedLayers = [];
    for (let i = 0; i < layers.length; i++) {
      const layer = layers[i], item = items[names[i]];
      if (layer === null) {
        children.push(flowChild(item)); expectedLayers.push(null); continue;
      }
      const shell = ui.stack({ key: layer.key, style: layer.style, interactive: false,
        pointerEvents: 'none', children: item === null ? [] : [flowChild(item)] });
      Object.freeze(shell.style);
      children.push(shell);
      expectedLayers.push({ style: shell.style, className: shell.class, children: captureOwnedChildren(shell.children) });
    }
    const root = ui.stack({ key: scope.key, style: props.style, interactive: false, pointerEvents: 'none', children });
    const expected = { className: root.class, children: captureOwnedChildren(root.children), layers: expectedLayers };
    guardRoot(root, expected);
    return guardComponentRoot(root, guardRoot, expected, guardStackStyle);
  });
}

/** Native overlay layout authoring; no render transforms, portal or isolation ownership. */
export const overlayLayout = Object.freeze({ define });
