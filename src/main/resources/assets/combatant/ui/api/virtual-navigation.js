/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const nodeTypes = globalThis.__combatant_ui_contract?.nodeTypes;
if (!Array.isArray(nodeTypes)) throw new Error('Missing generated UI node types for virtual navigation.');
const types = new Set(nodeTypes);
const MAX_FOCUS_DEPTH = 32;
const MIN_I64 = -(1n << 63n), MAX_I64 = (1n << 63n) - 1n;
// Full indexed keys are admitted by UiVirtualViewport.Index (Java String.isBlank),
// not by the raw data-key grammar in UiCollectionKeys (ECMAScript trim).
const NATIVE_NONBLANK = /[^\u0009-\u000D\u001C-\u0020\u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]/u;

function record(value, keys, label, observe = false) {
  if (value === null || typeof value !== 'object') throw new TypeError(`${label} must be a plain record.`);
  const proto = Object.getPrototypeOf(value);
  if (proto !== Object.prototype && proto !== null) throw new TypeError(`${label} must be a plain record.`);
  const descriptors = Object.getOwnPropertyDescriptors(value);
  if (Reflect.ownKeys(descriptors).length !== keys.length) throw new TypeError(`Invalid ${label} fields.`);
  return keys.map(key => {
    if (!Object.hasOwn(descriptors, key)) throw new TypeError(`Missing ${label} field: ${key}`);
    const d = descriptors[key];
    if (!d.enumerable || !Object.hasOwn(d, 'value')) throw new TypeError(`Invalid ${label} field: ${key}`);
    if (!observe) return d.value;
    // Selection snapshots may be tracked host props. Record the scalar read,
    // while still refusing authored getters and inconsistent proxy values.
    const observed = Reflect.get(value, key);
    if (!Object.is(observed, d.value)) throw new TypeError(`Inconsistent ${label} field: ${key}`);
    return observed;
  });
}

const ROW_ROOT = Object.freeze({ path: Object.freeze([]) });

function focusTarget(path = []) {
  if (!Array.isArray(path)) throw new TypeError('Virtual focus path must be an array.');
  if (path.length > MAX_FOCUS_DEPTH) throw new RangeError('Virtual focus path exceeds native depth limit.');
  const descriptors = Object.getOwnPropertyDescriptors(path);
  const size = descriptors.length.value;
  if (size > MAX_FOCUS_DEPTH) throw new RangeError('Virtual focus path exceeds native depth limit.');
  if (Reflect.ownKeys(descriptors).length !== size + 1) throw new TypeError('Virtual focus path must be a dense array.');
  if (size === 0) return ROW_ROOT;
  const result = new Array(size);
  for (let i = 0; i < size; i++) {
    const d = descriptors[i];
    if (d === undefined || !d.enumerable || !Object.hasOwn(d, 'value')) throw new TypeError('Invalid virtual focus segment.');
    const [key, type] = record(d.value, ['key', 'type'], 'virtual focus segment');
    if (typeof key !== 'string' || typeof type !== 'string' || !types.has(type)) {
      throw new TypeError('Invalid exact virtual focus key or native node type.');
    }
    result[i] = Object.freeze({ key, type });
  }
  return Object.freeze({ path: Object.freeze(result) });
}

function i64(value) {
  return typeof value === 'number' ? Number.isSafeInteger(value)
    : typeof value === 'bigint' && value >= MIN_I64 && value <= MAX_I64;
}

/** A detached display projection, never the owner-local Selection receipt. */
function selectionView(value) {
  const [generation, revision, key] = record(value, ['generation', 'revision', 'key'], 'virtual selection view', true);
  if (!i64(generation) || generation === 0 || generation === 0n || !i64(revision)
      || (key !== null && (typeof key !== 'string' || !NATIVE_NONBLANK.test(key)))) {
    throw new TypeError('Invalid virtual selection view.');
  }
  return Object.freeze({ generation, revision, key });
}

export const virtualNavigation = Object.freeze({ focusTarget, selectionView });
