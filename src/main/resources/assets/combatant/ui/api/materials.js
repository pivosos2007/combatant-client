/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// BEGIN GENERATED UI CONTRACT
// Generated from tools/ui-script-compiler/ui.schema.json; run generateUiApiContract to update.
const materialUnits = Object.freeze({"float":["SCALAR","FRACTION","LOGICAL_PX","DEGREES","NANOMETRES"],"argb":["ARGB"],"bool":["VALUE"],"int":["SCALAR","FRACTION","LOGICAL_PX","DEGREES","NANOMETRES","VALUE"],"vec2":["SCALAR","FRACTION","LOGICAL_PX","DEGREES","NANOMETRES","ARGB","VALUE"],"vec3":["SCALAR","FRACTION","LOGICAL_PX","DEGREES","NANOMETRES","ARGB","VALUE"],"vec4":["SCALAR","FRACTION","LOGICAL_PX","DEGREES","NANOMETRES","ARGB","VALUE"]});
const lightingSources = Object.freeze(["NONE","CAPTURED_SCENE","CURRENT_TARGET"]);
// END GENERATED UI CONTRACT

const MAX_PARAMETERS = 256;
const INT32_MIN = -0x80000000;
const INT32_MAX = 0x7fffffff;
const VECTOR_LENGTHS = Object.freeze({ vec2: 2, vec3: 3, vec4: 4 });
const BOX_TYPES = new Set(['panel', 'row', 'column', 'stack']);
const NONBLANK = /[^\u0009-\u000D\u001C-\u0020\u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]/u;
const own = (value, key) => Object.hasOwn(value, key);
const object = value => value !== null && typeof value === 'object';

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
  // Read through the tracked snapshot, not its descriptor. Nested objects can
  // be wrapped by dependency tracking; scalar observations must agree exactly.
  const observed = value[key];
  if ((!object(descriptor.value) || !object(observed)) && !Object.is(observed, descriptor.value)) {
    throw new TypeError(`${label}.${key} is an inconsistent detached data field.`);
  }
  return observed;
}

function fields(value, names, label) {
  record(value, label);
  const keys = Reflect.ownKeys(value);
  if (keys.length !== names.length || keys.some(key => !names.includes(key))) {
    throw new TypeError(`Unexpected fields in ${label}.`);
  }
  return Object.fromEntries(names.map(name => [name, data(value, name, label)]));
}

/** Reads a bounded dense native-list projection, rejecting extra own fields
 * rather than silently dropping them from the detached snapshot. */
function denseList(value, min, max, label) {
  if (!Array.isArray(value)) throw new TypeError(`${label} must be an array.`);
  const length = value.length;
  if (!Number.isSafeInteger(length) || length < min || length > max) {
    throw new RangeError(`${label} length is outside [${min}, ${max}].`);
  }
  if (Object.getOwnPropertyDescriptor(value, 'length')?.value !== length ||
      Reflect.ownKeys(value).length !== length + 1) {
    throw new TypeError(`${label} must contain only dense indexed data fields.`);
  }
  const result = [];
  for (let i = 0; i < length; i++) result.push(data(value, String(i), label));
  return result;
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

function integer32(value, label) {
  if (typeof value !== 'number' || !Number.isInteger(value) || value < INT32_MIN || value > INT32_MAX) {
    throw new RangeError(`${label} must be a signed 32-bit integer.`);
  }
  return value === 0 ? 0 : value;
}

function vector(value, length, label, metadata) {
  const entries = denseList(value, length, length, label);
  const result = new Array(length);
  for (let i = 0; i < length; i++) {
    result[i] = metadata ? exactFloat(entries[i], label) : nativeFloat(entries[i], label);
  }
  return Object.freeze(result);
}

function rangeBound(value, integer, label) {
  return integer ? integer32(value, label) : exactFloat(value, label);
}

function inRange(parameter, value) {
  if (parameter.range === null) return value;
  const [min, max] = parameter.range;
  if (typeof value === 'number') {
    if (value < min || value > max) throw new RangeError(`Material parameter ${parameter.name} is outside the declared range.`);
  } else {
    for (const component of value) {
      if (component < min || component > max) {
        throw new RangeError(`Material parameter ${parameter.name} is outside the declared range.`);
      }
    }
  }
  return value;
}

function decode(parameter, value, metadata = false) {
  const label = `Material parameter ${parameter.name}`;
  switch (parameter.kind) {
    case 'float': {
      const n = metadata ? exactFloat(value, label) : nativeFloat(value, label);
      return inRange(parameter, n);
    }
    case 'int': {
      return inRange(parameter, integer32(value, label));
    }
    case 'vec2': case 'vec3': case 'vec4': {
      return inRange(parameter, vector(value, VECTOR_LENGTHS[parameter.kind], label, metadata));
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
  if (typeof p.kind !== 'string' || !own(materialUnits, p.kind) || !materialUnits[p.kind].includes(p.unit)) {
    throw new TypeError(`Invalid material parameter kind or unit: ${p.name}`);
  }
  if (p.kind === 'float' || p.kind === 'int' || own(VECTOR_LENGTHS, p.kind)) {
    if (p.range !== null) {
      const range = denseList(p.range, 2, 2, 'Material parameter range');
      const integer = p.kind === 'int';
      const min = rangeBound(range[0], integer, 'Range minimum');
      const max = rangeBound(range[1], integer, 'Range maximum');
      if (min > max) throw new RangeError('Reversed material parameter range.');
      p.range = Object.freeze([min, max]);
    }
  } else if (p.range !== null) {
    throw new TypeError('Invalid material parameter range.');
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
  const byName = new Map(), parameters = [];
  for (const entry of denseList(m.parameters, 0, MAX_PARAMETERS, 'Material parameters')) {
    const p = parameterSnapshot(entry);
    if (byName.has(p.name)) throw new TypeError(`Duplicate material parameter: ${p.name}`);
    byName.set(p.name, p);
    parameters.push(p);
  }
  const defaultInputs = fields(m.defaultInputs, ['lighting', 'explicitBackdrop', 'materialTexture'], 'Material inputs');
  if (!lightingSources.includes(defaultInputs.lighting) || typeof defaultInputs.explicitBackdrop !== 'boolean' ||
      typeof defaultInputs.materialTexture !== 'boolean') {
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
  /**
   * Compiles the sparse values once into a root-preserving material modifier.
   * Apply through ui.modify (or the component modifiers pipeline) to a normalized
   * node returned by an owner-bound background or keyed shape presentation. The modifier adds
   * only the detached override record, not a native material or a family ID.
   * @param {object} [values] - Writable parameter values in this metadata's units.
   * @returns {function(object):object} Modifier capturing immutable decoded values.
   * @throws {TypeError} For invalid values, an incompatible root envelope, an
   * existing override declaration, or authored native material slots.
   * @throws {RangeError} For a value outside native float precision or its range.
   */
  function materialModifier(values, forShape) {
    const resolved = overrides(values);
    return node => {
      const root = fields(node, ['type', 'key', 'class', 'style', 'props', 'events', 'meta', 'children'],
        'Material root');
      if (forShape ? root.type !== 'shape' : !BOX_TYPES.has(root.type)) {
        throw new TypeError('Shape and background materials require their corresponding node routes.');
      }
      const props = record(root.props, 'Root props');
      const meta = record(root.meta, 'Root metadata');
      if (own(props, 'backgroundMaterial') || own(props, 'backgroundPaint') ||
          (forShape && own(props, 'material'))) {
        throw new TypeError('Script cannot supply native material or background paint slots.');
      }
      if (own(meta, 'overrides')) throw new TypeError('Root already declares material overrides.');
      if (own(meta, 'gradientPaint')) {
        const slots = record(data(meta, 'gradientPaint', 'Root metadata'), 'Gradient paint slots');
        if (own(slots, forShape ? 'fill' : 'background')) {
          throw new TypeError('Material and variable-stop fill require combined native paint admission.');
        }
      }
      const entries = [];
      for (const key of Reflect.ownKeys(meta)) {
        if (typeof key !== 'string') throw new TypeError('Root metadata requires string data fields.');
        entries.push([key, data(meta, key, 'Root metadata')]);
      }
      entries.push(['overrides', resolved]);
      root.meta = Object.fromEntries(entries);
      return root;
    };
  }
  return Object.freeze({ metadata, overrides,
    background: values => materialModifier(values, false),
    shape: values => materialModifier(values, true) });
}

export const materials = Object.freeze({ define });
