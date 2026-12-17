/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';

const MAX_LAYERS = 16;
const MAX_MODIFIERS = 128;
const NAME = /^[A-Za-z_][A-Za-z0-9_-]{0,127}$/;
const SHELL_STYLE = Object.freeze({ display: 'flex', flexDirection: 'column', alignItems: 'stretch' });
const FIELDS = ['name', 'style', 'modifiers'];
const INVOCATION_FIELDS = ['key', 'children', 'slots', 'class', 'styles', 'modifiers'];
const EMPTY = Object.freeze(Object.create(null));

/** Read an own enumerable data field through the supplied observation proxy. */
function data(value, key, label) {
  const entry = Object.getOwnPropertyDescriptor(value, key);
  if (!entry?.enumerable || !Object.hasOwn(entry, 'value')) {
    throw new TypeError(`${label} requires own enumerable data fields.`);
  }
  const observed = value[key], raw = entry.value;
  if ((raw === null || typeof raw !== 'object' || observed === null || typeof observed !== 'object') &&
      !Object.is(observed, raw)) throw new TypeError(`${label} has an inconsistent field.`);
  return observed;
}

/** Validate an exact plain-record envelope before observing its fields. */
function record(value, fields, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const keys = Reflect.ownKeys(value);
  const result = Object.create(null);
  for (const key of keys) {
    if (typeof key !== 'string' || (fields !== undefined && !fields.includes(key))) {
      throw new TypeError(`Unknown ${label} field: ${String(key)}.`);
    }
    result[key] = data(value, key, label);
  }
  return result;
}

/** Copy a bounded dense declaration array, with no accessor evaluation. */
function list(value, min, max, label) {
  if (!Array.isArray(value)) throw new TypeError(`${label} must be an array.`);
  const count = value.length;
  if (!Number.isSafeInteger(count) || count < min || count > max) {
    throw new RangeError(`${label} requires ${min}..${max} entries.`);
  }
  const result = new Array(count);
  for (let i = 0; i < count; i++) result[i] = data(value, String(i), label);
  return result;
}

function styleLayer(value, label) {
  return ui.styleModifier(record(value, undefined, label));
}

/** Compile named outer-to-inner box boundaries, not a second style/layout engine. */
function compile(layers) {
  const seen = new Set();
  let remaining = MAX_MODIFIERS;
  return list(layers, 1, MAX_LAYERS, 'Modifier layers').map(declaration => {
    const layer = record(declaration, FIELDS, 'Modifier layer');
    const name = layer.name;
    if (typeof name !== 'string' || !NAME.test(name) || seen.has(name)) {
      throw new TypeError('Modifier layer names must be distinct identifiers.');
    }
    seen.add(name);
    const modifiers = layer.modifiers === undefined ? [] : list(layer.modifiers, 0, remaining, 'Layer modifiers');
    remaining -= modifiers.length;
    for (const modifier of modifiers) {
      if (typeof modifier !== 'function') throw new TypeError('Layer modifiers must be functions.');
    }
    if (layer.style !== undefined) modifiers.unshift(styleLayer(layer.style, 'Layer style'));
    return { name, key: 'modifier-layer:' + name, modifiers: Object.freeze(modifiers) };
  });
}

/** Guard a passive shell and revalidate the existing guard of its one child. */
function guardLayer(node, expected) {
  validateOwnedShell(node, expected);
  revalidateOwnedComponent(node.children[0]);
}

/**
 * Defines an explicit sequence of native panel boundaries. Declarations are
 * ordered outermost to innermost. Within each panel, canonical ui.modify style
 * coalescing and modifier order remain authoritative. No implicit boundaries,
 * automatic input owners, framebuffer isolation or custom layout are introduced.
 * Each invocation must contain exactly one keyed normalized content root.
 * @param {string} id - Semantic component identity.
 * @param {readonly object[]} layers - 1..16 named boundaries, up to 128 custom modifiers total.
 * @returns {Function} Semantic component with stable inner layer keys and optional named style overrides.
 * @throws {TypeError|RangeError} For malformed declarations, content, overrides or guard violations.
 */
function define(id, layers) {
  const compiled = compile(layers);
  const names = compiled.map(layer => layer.name);
  return ui.component(id, {}, (props, scope) => {
    for (const field of Reflect.ownKeys(props)) {
      if (!INVOCATION_FIELDS.includes(field)) throw new TypeError(`Unknown modifier layer prop: ${String(field)}.`);
    }
    if (!scope.localKey.trim()) throw new TypeError('Modifier layers require a stable nonblank key.');
    if (scope.children.length !== 1 || Object.keys(scope.slots).length) {
      throw new TypeError('Modifier layers require exactly one content root, without slots.');
    }
    let child = scope.children[0];
    if (typeof child.key !== 'string' || !child.key.trim()) {
      throw new TypeError('Modifier layer content requires a stable nonblank key.');
    }
    revalidateOwnedComponent(child);
    const overrides = props.styles === undefined ? EMPTY : record(props.styles, names, 'Layer style overrides');
    // Compile overrides before constructing any panel or invoking custom modifiers.
    const dynamic = compiled.map(layer => overrides[layer.name] === undefined ? undefined :
      styleLayer(overrides[layer.name], 'Layer style override'));
    for (let i = compiled.length - 1; i >= 0; i--) {
      const layer = compiled[i];
      const root = ui.panel({ key: i === 0 ? scope.key : layer.key,
        class: i === 0 ? props.class : undefined, style: SHELL_STYLE,
        interactive: false, pointerEvents: 'none', children: [child] });
      // Install before running any user modifier; do not strip existing child guards.
      const expected = captureOwnedChildren(root.children);
      validateOwnedShell(root, expected);
      const guarded = guardComponentRoot(root, guardLayer, expected);
      const override = dynamic[i];
      child = override === undefined ? ui.modify(guarded, ...layer.modifiers) :
        ui.modify(guarded, ...layer.modifiers, override);
    }
    return child;
  });
}

/** Explicit ordered geometric boxes using the existing canonical modifier pipeline. */
export const modifierLayers = Object.freeze({ define });
