/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const MAX_FIELDS = 128;
const MIN_LONG = -(1n << 63n);
const MAX_LONG = (1n << 63n) - 1n;

function long(value) {
  return typeof value === 'number' ? Number.isSafeInteger(value)
    : typeof value === 'bigint' && value >= MIN_LONG && value <= MAX_LONG;
}

const number = value => typeof value === 'number';
const boolean = value => typeof value === 'boolean';
const string = value => typeof value === 'string';
const validators = Object.freeze({
  long, double: number, boolean,
  theme: string, locale: string, density: string, typography: string,
  reducedMotion: boolean, preview: boolean,
});

function reader(name, kind, validate) {
  return function read(props) {
    if (props === null || typeof props !== 'object' || Array.isArray(props)) {
      throw new TypeError('Mounted state requires snapshot props.');
    }
    // Read through the original tracked props even when the value is absent.
    const value = props[name];
    if (!Object.hasOwn(props, name)) throw new TypeError(`Missing mounted field '${name}'.`);
    if (!validate(value)) throw new TypeError(`Mounted field '${name}' must be ${kind}.`);
    return value;
  };
}

/**
 * Compile readers once per module for the names and kinds in a native
 * UiMountedState.Definition. Each call observes only its selected field of the
 * supplied snapshot. Missing fields are errors; bootstrap values must be supplied
 * by the host. A reader carries neither a mounted capability nor a snapshot.
 */
function define(fields) {
  if (fields === null || typeof fields !== 'object' || Array.isArray(fields)) {
    throw new TypeError('Mounted field declaration must be a plain object.');
  }
  const prototype = Object.getPrototypeOf(fields);
  if (prototype !== Object.prototype && prototype !== null) {
    throw new TypeError('Mounted field declaration must be a plain object.');
  }
  const names = Reflect.ownKeys(fields);
  if (names.length === 0 || names.length > MAX_FIELDS) {
    throw new RangeError('Mounted field count must be between 1 and 128.');
  }
  const result = Object.create(null);
  for (const name of names) {
    if (typeof name !== 'string' || !Object.prototype.propertyIsEnumerable.call(fields, name)) {
      throw new TypeError('Mounted field names must be enumerable strings.');
    }
    const kind = fields[name];
    if (typeof kind !== 'string' || !Object.hasOwn(validators, kind)) {
      throw new TypeError(`Unknown mounted field kind for '${name}'.`);
    }
    result[name] = reader(name, kind, validators[kind]);
  }
  return Object.freeze(result);
}

export const mounted = Object.freeze({ define });
