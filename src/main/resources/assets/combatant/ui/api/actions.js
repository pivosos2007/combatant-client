/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

const MAX_NAME_LENGTH = 64;
const MAX_COMPONENT_HOPS = 255;
const NAME_START = /^[A-Za-z_]/u;
const INVALID_NAME_CHAR = /[^A-Za-z0-9_-]/u;

/**
 * Builds a detached lexical reference for a native mounted action.
 * The registry resolves the committed origin and exact lexical owner at dispatch, then
 * checks the registration, input eligibility, event type and argument policy. A string
 * can outlive that registration without preserving its authority; an absent or retired
 * owner is rejected rather than searched for by name in another scope.
 *
 * @param {string} name - Local name, 1–64 ASCII characters matching [A-Za-z_][A-Za-z0-9_-]*.
 * @param {object} [options] - Own enumerable data fields only; hops count logical component
 * identities outward from the innermost origin (including wrappers on one native node).
 * Hops default to zero; argument defaults to an empty opaque string.
 * @returns {string} Canonical reference; zero hops and empty argument are omitted.
 * @throws {TypeError} For invalid name, options or argument, including a trailing U+0000–U+0020.
 * @throws {RangeError} If hops is not an integer in [0, 255].
 */
function mounted(name, options) {
  if (typeof name !== 'string' || name.length === 0 || name.length > MAX_NAME_LENGTH ||
      !NAME_START.test(name) || INVALID_NAME_CHAR.test(name)) {
    throw new TypeError('Mounted action name must match [A-Za-z_][A-Za-z0-9_-]* (1–64 characters).');
  }
  let hops = 0, argument = '';
  if (options !== undefined) {
    if (options === null || typeof options !== 'object' ||
        (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
      throw new TypeError('Mounted action options must be a plain object.');
    }
    for (const key of Reflect.ownKeys(options)) {
      if (key !== 'hops' && key !== 'argument') throw new TypeError('Unknown mounted action option: ' + String(key));
      const field = Object.getOwnPropertyDescriptor(options, key);
      if (!field || !field.enumerable || !Object.hasOwn(field, 'value')) {
        throw new TypeError('Mounted action options must be own enumerable data fields.');
      }
      if (field.value === undefined) continue;
      if (key === 'hops') hops = field.value;
      else argument = field.value;
    }
  }
  if (!Number.isInteger(hops) || hops < 0 || hops > MAX_COMPONENT_HOPS) {
    throw new RangeError('Mounted action hops must be an integer from 0 to 255.');
  }
  if (typeof argument !== 'string') throw new TypeError('Mounted action argument must be a string.');
  // UiActionRef.parse trims the entire reference with Java String.trim(). Reject
  // arguments that would otherwise change before the native validator sees them.
  if (argument.length && argument.charCodeAt(argument.length - 1) <= 0x20) {
    throw new TypeError('Mounted action argument cannot end with U+0000–U+0020.');
  }
  return '@mounted.' + (hops === 0 ? '' : hops + '.') + name + (argument.length ? ':' + argument : '');
}

/** Authoring helpers for detached action references. Registration and dispatch remain native. */
export const actions = Object.freeze({ mounted });
