/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const own = (value, key) => Object.hasOwn(value, key);
const BLUR_OPTION_FIELDS = ['brightness', 'opacity', 'mask'];
const BLUR_MASK_FIELDS = ['from', 'to', 'angle'];
const FIELD_SETS = new WeakMap();

function allowedSet(allowed) {
  let set = FIELD_SETS.get(allowed);
  if (set === undefined) {
    set = new Set(allowed);
    FIELD_SETS.set(allowed, set);
  }
  return set;
}

function dataRecord(value, allowed, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain data record.`);
  }
  const allowedFields = allowed === null ? null : allowedSet(allowed);
  const result = Object.create(null);
  for (const key of Reflect.ownKeys(value)) {
    const field = Object.getOwnPropertyDescriptor(value, key);
    if (typeof key !== 'string' || (allowedFields !== null && !allowedFields.has(key)) ||
        !field?.enumerable || !own(field, 'value')) {
      throw new TypeError(`Invalid ${label} field: ${String(key)}.`);
    }
    const observed = value[key];
    if ((field.value === null || typeof field.value !== 'object' ||
         observed === null || typeof observed !== 'object') && !Object.is(observed, field.value)) {
      throw new TypeError(`Inconsistent ${label} field: ${key}.`);
    }
    result[key] = observed;
  }
  return result;
}

function nativeFloat(value, min, max, label) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded) || value < min || value > max || (rounded === 0 && value !== 0)) {
    throw new RangeError(`Invalid ${label}.`);
  }
  return rounded === 0 ? 0 : rounded;
}

const fraction = (value, label) => nativeFloat(value, 0, 1, label);
const magnitude = (value, label) => nativeFloat(value, 0, Infinity, label);
const ROOT_TYPES = new Set(['panel', 'row', 'column', 'stack']);

/**
 * Compile visual blur parameters for one explicitly owner-admitted box background.
 * The result is a detached declaration, never a capture request or a GPU resource.
 * Radius is a logical standard deviation; brightness and opacity are independent.
 * The optional mask is the native full-domain two-stop linear alpha ramp.
 * @returns {function(object):object} Root-preserving modifier for ui.modify.
 * @throws {TypeError} For conflicting or unsupported declarations.
 * @throws {RangeError} For invalid numeric values.
 */
function modifier(radius, options = {}) {
  const fields = dataRecord(options, BLUR_OPTION_FIELDS, 'Backdrop blur options');
  const brightness = own(fields, 'brightness') ? magnitude(fields.brightness, 'blur brightness') : 1;
  const opacity = own(fields, 'opacity') ? fraction(fields.opacity, 'blur opacity') : 1;
  let mask = null;
  if (own(fields, 'mask')) {
    const m = dataRecord(fields.mask, BLUR_MASK_FIELDS, 'Backdrop blur mask');
    mask = Object.freeze({ from: fraction(m.from, 'mask start alpha'), to: fraction(m.to, 'mask end alpha'),
      angle: own(m, 'angle') ? nativeFloat(m.angle, -Infinity, Infinity, 'mask angle') : 90 });
  }
  const declaration = Object.freeze({ radius: magnitude(radius, 'blur radius'), brightness, opacity, mask });
  return node => {
    if (node === null || typeof node !== 'object' || !ROOT_TYPES.has(node.type)) {
      throw new TypeError('Backdrop blur requires a panel, row, column or stack root.');
    }
    const props = dataRecord(node.props, null, 'Root props');
    const meta = dataRecord(node.meta, null, 'Root metadata');
    if (own(props, 'backdropBlur') || own(props, 'blurMask') || props.materialRippleSurface === true ||
        own(meta, 'backdropBlur') || node.style?.liquidGlass === true) {
      throw new TypeError('Conflicting backdrop blur declaration.');
    }
    return { ...node, meta: { ...meta, backdropBlur: declaration } };
  };
}

export const backdropBlur = Object.freeze({ modifier });
