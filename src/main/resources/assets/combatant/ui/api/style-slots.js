/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';

const EMPTY = Object.freeze(Object.create(null));
const MAX_SLOTS = 32, MAX_AXES = 32, MAX_OPTIONS = 256, MAX_COMPOUNDS = 256;
const own = (map, key) => Object.hasOwn(map, key);
const field = (map, key) => own(map, key) ? map[key] : undefined;
const fallback = (value, defaultValue) => value === undefined ? defaultValue : value;

/**
 * Checks a plain record's own fields before a consumer reads them.
 * @returns {object} Original record; this check does not copy or freeze it.
 * @throws {TypeError} For non-records, empty keys, symbols, hidden fields or accessors.
 */
function record(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  for (const key of Reflect.ownKeys(value)) {
    const descriptor = Object.getOwnPropertyDescriptor(value, key);
    if (typeof key !== 'string' || !key.trim() || !descriptor.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`${label} requires nonblank enumerable string data fields.`);
    }
  }
  return value;
}

/**
 * Captures a bounded dense array by its own indexed data slots.
 * Custom iterators are not consulted; accessor and inherited slots are invalid.
 * @throws {RangeError} If the value is not an array or its length is outside the budget.
 * @throws {TypeError} If an indexed slot is missing or is not enumerable data.
 */
function arrayEntries(value, min, max, label) {
  if (!Array.isArray(value)) throw new RangeError(`Invalid ${label} array.`);
  const length = value.length;
  if (!Number.isSafeInteger(length) || length < min || length > max) {
    throw new RangeError(`${label} requires ${min}–${max} entries.`);
  }
  const entries = new Array(length);
  for (let i = 0; i < length; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(value, String(i));
    if (!descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`${label} requires dense data entries.`);
    }
    // Read through the original array after checking the slot for tracked inputs.
    entries[i] = value[i];
  }
  return entries;
}

/** Rejects unknown fields after checking the data-record envelope. Returns the original record. */
function fields(value, allowed, label) {
  for (const key of Object.keys(record(value, label))) {
    if (!allowed.includes(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}

/**
 * Checks a sparse region-to-style map. An absent map uses a shared empty record;
 * declared maps retain their original references until their styles are compiled.
 * @throws {TypeError} If a region is unknown or its style is not a data record.
 */
function slotLayers(value, names, label) {
  if (value === undefined) return EMPTY;
  fields(value, names, label);
  for (const name of Object.keys(value)) record(value[name], `${label}.${name}`);
  return value;
}

/**
 * Compiles independent region recipes over one shared variant selection.
 * Region names label styles, not native nodes; no node ownership, native state subscription
 * or layout evaluation is established. Every region receives the same axes and options.
 * @param {object} definition - 1–32 unique regions, sparse base styles, up to 32 axes,
 * 256 total options and 256 compound conditions. Axis order and compound order determine precedence.
 * @returns {function} Resolver producing a frozen region map of fresh style records;
 * its modifiers method instead captures ordered style operations for existing nodes.
 * @throws {TypeError} If a definition field, region, style or selection is invalid.
 * @throws {RangeError} If an axis is empty or a region/axis/option/compound limit is exceeded.
 */
function define(definition) {
  fields(definition, ['slots', 'base', 'variants', 'defaults', 'compound'], 'Slot recipe');
  const authored = arrayEntries(field(definition, 'slots'), 1, MAX_SLOTS, 'Slot regions');
  const names = [], seen = new Set();
  for (const name of authored) {
    if (typeof name !== 'string' || !name.trim() || seen.has(name)) throw new TypeError('Invalid or duplicate style slot.');
    seen.add(name);
    names.push(name);
  }
  const base = slotLayers(field(definition, 'base'), names, 'Slot base');
  const variants = fallback(field(definition, 'variants'), EMPTY);
  const axes = Object.keys(record(variants, 'Slot variants'));
  if (axes.length > MAX_AXES) throw new RangeError('Slot recipe axis budget exceeded.');
  let optionCount = 0;
  const axisEntries = axes.map(axis => {
    const options = Object.keys(record(variants[axis], `Variant ${axis}`));
    if (options.length === 0 || (optionCount += options.length) > MAX_OPTIONS) {
      throw new RangeError('Slot recipe option budget exceeded or empty axis.');
    }
    return [axis, options.map(option => [option, slotLayers(record(variants[axis][option], `${axis}.${option}`), names, `${axis}.${option}`)])];
  });
  const defaults = fallback(field(definition, 'defaults'), EMPTY);
  record(defaults, 'Slot defaults');
  const compound = arrayEntries(fallback(field(definition, 'compound'), []), 0, MAX_COMPOUNDS, 'Compound slot variants');
  const compounds = compound.map(entry => {
    fields(entry, ['when', 'slots'], 'Compound slot variant');
    return { when: record(field(entry, 'when'), 'Compound condition'),
      slots: slotLayers(record(field(entry, 'slots'), 'Compound slots'), names, 'Compound slots') };
  });
  // Every region receives every axis and option, including empty layers, so
  // the canonical recipe validates the same selection and compounds for all.
  const recipes = names.map(name => {
    const local = Object.create(null);
    for (const [axis, options] of axisEntries) {
      const entries = Object.create(null);
      for (const [option, layers] of options) entries[option] = field(layers, name) ?? EMPTY;
      local[axis] = entries;
    }
    return ui.styleRecipe({ base: field(base, name), variants: local, defaults,
      compound: compounds.map(entry => ({ when: entry.when, style: field(entry.slots, name) ?? EMPTY })) });
  });
  /** Resolves every region before returning a map. No style is applied during resolution. */
  function resolveSlots(selection, layers, asModifiers) {
    if (selection !== undefined) record(selection, 'Slot selection');
    fields(layers, ['theme', 'override'], 'Slot layers');
    const theme = slotLayers(field(layers, 'theme'), names, 'Slot theme');
    const override = slotLayers(field(layers, 'override'), names, 'Slot override');
    const result = Object.create(null);
    for (let i = 0; i < names.length; i++) {
      const name = names[i];
      const local = { theme: field(theme, name), override: field(override, name) };
      const recipe = recipes[i];
      result[name] = asModifiers ? recipe.modifier(selection, local) : recipe(selection, local);
    }
    return Object.freeze(result);
  }
  const resolve = (selection, layers = EMPTY) => resolveSlots(selection, layers, false);
  /** Captures independent ordered modifiers for each region without retaining node references. */
  resolve.modifiers = (selection, layers = EMPTY) => resolveSlots(selection, layers, true);
  return resolve;
}

/** Shared multi-region style authoring over the canonical recipe compiler. */
export const styleSlots = Object.freeze({ define });
