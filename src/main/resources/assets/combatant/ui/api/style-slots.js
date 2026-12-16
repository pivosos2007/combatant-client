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

function fields(value, allowed, label) {
  for (const key of Object.keys(record(value, label))) {
    if (!allowed.includes(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}

function slotLayers(value, names, label) {
  if (value === undefined) return EMPTY;
  fields(value, names, label);
  for (const name of Object.keys(value)) record(value[name], `${label}.${name}`);
  return value;
}

/** Compiles independent region recipes over one shared selection. Styles retain
 * native layer precedence; regions neither create nodes nor own interaction state. */
function define(definition) {
  fields(definition, ['slots', 'base', 'variants', 'defaults', 'compound'], 'Slot recipe');
  const authored = field(definition, 'slots');
  if (!Array.isArray(authored) || authored.length < 1 || authored.length > MAX_SLOTS) {
    throw new RangeError(`Slot recipe requires 1–${MAX_SLOTS} regions.`);
  }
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
  const compound = fallback(field(definition, 'compound'), []);
  if (!Array.isArray(compound) || compound.length > MAX_COMPOUNDS) throw new RangeError('Invalid compound slot variants.');
  const compounds = Array.from(compound, entry => {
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
  return (selection, layers = EMPTY) => {
    if (selection !== undefined) record(selection, 'Slot selection');
    fields(layers, ['theme', 'override'], 'Slot layers');
    const theme = slotLayers(field(layers, 'theme'), names, 'Slot theme');
    const override = slotLayers(field(layers, 'override'), names, 'Slot override');
    const result = Object.create(null);
    for (let i = 0; i < names.length; i++) {
      const name = names[i];
      result[name] = recipes[i](selection, { theme: field(theme, name), override: field(override, name) });
    }
    return Object.freeze(result);
  };
}

export const styleSlots = Object.freeze({ define });
