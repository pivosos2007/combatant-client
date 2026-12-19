/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { environment } from './environment.js';
import { styleSlots } from './style-slots.js';

const EMPTY = Object.freeze(Object.create(null));
const REPLACEMENT_FIELDS = ['base', 'variants', 'defaults', 'compound'];
const DEFINITION_FIELDS = ['slots', ...REPLACEMENT_FIELDS];
const own = (value, key) => Object.hasOwn(value, key);

/**
 * Captures a cold declaration envelope without invoking ordinary getters or a custom iterator.
 * Descriptor values are intentionally used for cold kit declarations, not tracked live inputs.
 * Nested style layers are validated and compiled by the canonical slot recipe.
 * @param {object} value Plain declaration record.
 * @param {string} label Diagnostic field name.
 * @param {readonly string[]|undefined} allowed Fixed allowed names, or unrestricted names.
 * @param {number} limit Maximum own fields.
 * @returns {object} Private null-prototype snapshot; nested values are borrowed until compilation.
 * @throws {TypeError} For non-records, unknown fields, accessors or other invalid field descriptors.
 * @throws {RangeError} If an unrestricted map exceeds its declaration budget.
 */
function dataRecord(value, label, allowed, limit) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const keys = Reflect.ownKeys(value);
  if (keys.length > limit) {
    if (allowed !== undefined) throw new TypeError(`${label} contains unknown fields.`);
    throw new RangeError(`${label} exceeds its declaration budget.`);
  }
  const result = Object.create(null);
  for (const key of keys) {
    const descriptor = Object.getOwnPropertyDescriptor(value, key);
    if (typeof key !== 'string' || !key.trim() || !descriptor?.enumerable || !own(descriptor, 'value') ||
        (allowed !== undefined && !allowed.includes(key))) {
      throw new TypeError(`${label} contains an invalid field: ${String(key)}.`);
    }
    result[key] = descriptor.value;
  }
  return result;
}

/**
 * Captures 1–32 dense slot names without iteration; styleSlots checks name uniqueness and validity.
 * @param {readonly string[]} value Authored slot array.
 * @returns {readonly string[]} Frozen independent name array.
 * @throws {TypeError|RangeError} For nonarrays, invalid entries or lengths outside the slot budget.
 */
function slotNames(value) {
  if (!Array.isArray(value)) throw new TypeError('Style template slots must be an array.');
  const length = Object.getOwnPropertyDescriptor(value, 'length')?.value;
  if (!Number.isSafeInteger(length) || length < 1 || length > 32) {
    throw new RangeError('Style template requires 1–32 slots.');
  }
  const names = new Array(length);
  for (let i = 0; i < names.length; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(value, String(i));
    if (!descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError('Style template slots require dense data entries.');
    }
    names[i] = descriptor.value;
  }
  return Object.freeze(names);
}

/**
 * Captures the fixed variant schema and orders replacement layers by that schema.
 * A replacement must expose exactly those axes and options, including empty layers for options
 * without presentation changes. Canonical declaration order is retained across replacements.
 * @param {object|undefined} value Authored variant map; undefined means no variants.
 * @param {readonly object[]|undefined} expected Previously captured schema, or undefined for the fallback.
 * @returns {object} Private ordered variant map and frozen schema; style values are not yet compiled.
 * @throws {TypeError} If a map is malformed or its keys differ from the expected schema.
 * @throws {RangeError} If the 32-axis or 256-option limit is exceeded, or an axis is empty.
 */
function captureVariants(value, expected) {
  const raw = value === undefined ? EMPTY : dataRecord(value, 'Template variants', undefined, 32);
  const axes = expected === undefined ? Object.keys(raw) : expected.map(entry => entry.axis);
  if (Object.keys(raw).length !== axes.length || axes.some(axis => !own(raw, axis))) {
    throw new TypeError('Style template replacement must preserve variant axes.');
  }
  const variants = Object.create(null), schema = [];
  let count = 0;
  for (let i = 0; i < axes.length; i++) {
    const axis = axes[i];
    const authored = dataRecord(raw[axis], `Template variant ${axis}`, undefined, 256);
    const options = expected === undefined ? Object.keys(authored) : expected[i].options;
    if (Object.keys(authored).length !== options.length || options.some(option => !own(authored, option))) {
      throw new TypeError(`Style template replacement must preserve options of ${axis}.`);
    }
    if (options.length === 0 || (count += options.length) > 256) {
      throw new RangeError('Style template variant option budget exceeded or empty axis.');
    }
    const ordered = Object.create(null);
    for (const option of options) ordered[option] = authored[option];
    variants[axis] = ordered;
    schema.push(Object.freeze({ axis, options: Object.freeze([...options]) }));
  }
  return { variants, schema: Object.freeze(schema) };
}

/**
 * Defines one presentation-only template resource, with a fixed region and variant schema.
 * The fallback and every replacement are compiled through styleSlots at declaration time.
 * The environment key is private and identity-based; names are diagnostic, not global IDs.
 * @param {string} name Diagnostic template name, not a component key or native capability.
 * @param {object} definition Complete fallback recipe, including slot and variant declarations.
 * @returns {object} Immutable handle for lexical binding, default reset and recipe lookup.
 * @throws {TypeError|RangeError} For invalid declarations, incompatible replacement schemas or scopes.
 */
function define(name, definition) {
  if (typeof name !== 'string' || !name.trim() || name.length > 240) {
    throw new TypeError('Style template requires a nonblank diagnostic name (up to 240 characters).');
  }
  const initial = dataRecord(definition, 'Style template', DEFINITION_FIELDS, DEFINITION_FIELDS.length);
  const slots = slotNames(initial.slots);
  const { variants, schema } = captureVariants(initial.variants);
  const issued = new WeakSet();
  // Freeze each callable including its modifiers property before the environment stores it.
  function compile(declaration, orderedVariants) {
    const recipe = Object.freeze(styleSlots.define({ ...declaration, slots, variants: orderedVariants }));
    issued.add(recipe);
    return recipe;
  }
  const fallback = compile(initial, variants);
  const key = environment.key('styleTemplate:' + name, fallback, recipe => {
    if (!issued.has(recipe)) throw new TypeError('Unknown style template recipe.');
    return recipe;
  });
  return Object.freeze({
    /** Compile a complete visual replacement; absent layers are empty, not inherited.
     * No change is made to any scope until its owner derives a scope with this binding. */
    bind(replacement) {
      const declaration = dataRecord(replacement, 'Style template replacement', REPLACEMENT_FIELDS, REPLACEMENT_FIELDS.length);
      const ordered = captureVariants(declaration.variants, schema).variants;
      return environment.bind(key, compile(declaration, ordered));
    },
    /** Restore the template's fallback in a derived scope, not the preceding ancestor. */
    reset() { return environment.reset(key); },
    /** Return the effective immutable compiled recipe; no node, native state or resource acquisition. */
    forScope(scope) { return environment.read(scope, key); },
  });
}

/** Scoped replacement of visual slot recipes using existing environment and style lowering. */
export const styleTemplate = Object.freeze({ define });
