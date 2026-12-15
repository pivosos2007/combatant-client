/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const MAX_PARAMETERS = 256;
const NONBLANK = /[^\u0009-\u000D\u001C-\u0020\u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]/u;
const own = (value, key) => Object.hasOwn(value, key);

function nonblank(value, label) {
  if (typeof value !== 'string' || !NONBLANK.test(value)) throw new TypeError(`${label} must be a nonblank string.`);
  return value;
}

function record(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  return value;
}

function data(value, key, label) {
  const descriptor = Object.getOwnPropertyDescriptor(value, key);
  if (descriptor === undefined || !descriptor.enumerable || !own(descriptor, 'value')) {
    throw new TypeError(`${label}.${key} must be an own enumerable data field.`);
  }
  // Read through the tracked snapshot, not its descriptor.
  return value[key];
}

function fields(value, names, label) {
  record(value, label);
  const keys = Reflect.ownKeys(value);
  if (keys.length !== names.length || keys.some(key => !names.includes(key))) {
    throw new TypeError(`Unexpected fields in ${label}.`);
  }
  return Object.fromEntries(names.map(name => [name, data(value, name, label)]));
}

function nativeFloat(value, label) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded) || (rounded === 0 && value !== 0)) {
    throw new RangeError(`${label} is outside finite native float precision.`);
  }
  return rounded;
}

function exactFloat(value, label) {
  const rounded = nativeFloat(value, label);
  if (!Object.is(rounded, value)) throw new TypeError(`${label} must be an exact native float.`);
  return rounded;
}

function decode(parameter, value, metadata = false) {
  const label = `Material parameter ${parameter.name}`;
  switch (parameter.kind) {
    case 'float': {
      const n = metadata ? exactFloat(value, label) : nativeFloat(value, label);
      if (parameter.range !== null && (n < parameter.range[0] || n > parameter.range[1])) {
        throw new RangeError(`${label} is outside the declared range.`);
      }
      return n;
    }
    case 'argb': {
      if (!metadata && typeof value === 'string' && /^#(?:[\da-fA-F]{6}|[\da-fA-F]{8})$/.test(value)) {
        const bits = Number.parseInt(value.slice(1), 16);
        return (value.length === 7 ? bits | 0xff000000 : bits) | 0;
      }
      if (Number.isInteger(value) && value >= -0x80000000 && value <= (metadata ? 0x7fffffff : 0xffffffff)) {
        return value | 0;
      }
      break;
    }
    case 'bool': if (typeof value === 'boolean') return value; break;
    default: throw new TypeError(`Unsupported material parameter kind: ${parameter.kind}`);
  }
  throw new TypeError(`Invalid ${label}.`);
}

function parameterSnapshot(value) {
  const p = fields(value, ['name', 'unit', 'kind', 'defaultValue', 'range'], 'Material parameter');
  nonblank(p.name, 'Parameter name');
  nonblank(p.unit, 'Parameter unit');
  if (p.kind === 'float') {
    if (p.unit === 'ARGB' || p.unit === 'VALUE') throw new TypeError('Invalid float parameter unit.');
    if (p.range !== null) {
      if (!Array.isArray(p.range) || p.range.length !== 2) throw new TypeError('Invalid material parameter range.');
      const min = exactFloat(data(p.range, '0', 'Range'), 'Range minimum');
      const max = exactFloat(data(p.range, '1', 'Range'), 'Range maximum');
      if (min > max) throw new RangeError('Reversed material parameter range.');
      p.range = Object.freeze([min, max]);
    }
  } else if (p.range !== null || (p.kind === 'argb' && p.unit !== 'ARGB') ||
      (p.kind === 'bool' && p.unit !== 'VALUE')) {
    throw new TypeError('Invalid material parameter unit or range.');
  }
  p.defaultValue = decode(p, p.defaultValue, true);
  return Object.freeze(p);
}

/** Compile a detached host metadata snapshot into a sparse override authoring contract.
 * The result carries no material capability. The owner must re-admit the current
 * definition, parameter values and resulting native inputs at publication. */
function define(value) {
  const m = fields(value, ['id', 'parameters', 'defaultInputs'], 'Material metadata');
  nonblank(m.id, 'Material ID');
  if (!Array.isArray(m.parameters) || m.parameters.length > MAX_PARAMETERS) {
    throw new RangeError('Material parameter count exceeds the authoring limit.');
  }
  const byName = new Map(), parameters = [];
  for (let i = 0; i < m.parameters.length; i++) {
    const p = parameterSnapshot(data(m.parameters, String(i), 'Parameters'));
    if (byName.has(p.name)) throw new TypeError(`Duplicate material parameter: ${p.name}`);
    byName.set(p.name, p);
    parameters.push(p);
  }
  const defaultInputs = fields(m.defaultInputs, ['lighting', 'explicitBackdrop', 'materialTexture'], 'Material inputs');
  nonblank(defaultInputs.lighting, 'Material lighting');
  if (typeof defaultInputs.explicitBackdrop !== 'boolean' || typeof defaultInputs.materialTexture !== 'boolean') {
    throw new TypeError('Invalid material input metadata.');
  }
  const metadata = Object.freeze({ id: m.id, parameters: Object.freeze(parameters), defaultInputs: Object.freeze(defaultInputs) });
  const empty = Object.freeze({});
  function overrides(value = empty) {
    record(value, 'Material overrides');
    const keys = Reflect.ownKeys(value);
    if (keys.length > byName.size) throw new TypeError('Too many material overrides.');
    if (!keys.length) return empty;
    const entries = [];
    for (const key of keys) {
      const p = byName.get(key);
      if (p === undefined) throw new TypeError(`Unknown or non-writable material parameter: ${String(key)}`);
      entries.push([key, decode(p, data(value, key, 'Overrides'))]);
    }
    return Object.freeze(Object.fromEntries(entries));
  }
  return Object.freeze({ metadata, overrides });
}

export const materials = Object.freeze({ define });
