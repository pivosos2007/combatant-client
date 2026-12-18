/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { theme } from './theme.js';

const KEYS = new WeakMap(), BINDINGS = new WeakMap(), SCOPES = new WeakMap();
const MAX_BINDINGS = 128, MAX_VALUES = 256;
const own = (value, key) => Object.hasOwn(value, key);

function opaque() { return Object.freeze(Object.create(null)); }

/**
 * Creates a local, identity-keyed declaration. Names are diagnostic only. The
 * decoder runs at declaration/binding time, never during lookup. A custom decoder
 * must return immutable data (or an existing immutable authoring declaration).
 * It must not grant native capabilities or perform model writes.
 */
function declareKey(name, fallback, decode, monotonic = false) {
  if (typeof name !== 'string' || !name.trim() || name.length > 256 || typeof decode !== 'function') {
    throw new TypeError('Environment key requires a nonblank name and decoder.');
  }
  const key = opaque();
  KEYS.set(key, { name, fallback: decode(fallback), decode, monotonic });
  return key;
}

function requireKey(key) {
  const definition = KEYS.get(key);
  if (definition === undefined) throw new TypeError('Unknown environment key.');
  return definition;
}

function requireScope(scope) {
  const values = SCOPES.get(scope);
  if (values === undefined) throw new TypeError('Unknown environment scope.');
  return values;
}

function boolean(value) {
  if (typeof value !== 'boolean') throw new TypeError('Environment policy requires a boolean.');
  return value;
}

function locale(value) {
  if (value !== undefined && (typeof value !== 'string' || !value.trim() || value.length > 128)) {
    throw new TypeError('Environment locale requires a nonblank locale token or undefined.');
  }
  return value;
}

function direction(value) {
  if (value !== 'ltr' && value !== 'rtl') throw new TypeError('Environment direction must be ltr or rtl.');
  return value;
}

function scale(value) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded) || rounded <= 0) throw new TypeError('Environment scale must be a positive native float.');
  return rounded;
}

const EDGES = ['left', 'top', 'right', 'bottom'];
/** Copies one complete owner-supplied logical safe-area observation. Undefined means unavailable. */
function safeArea(value) {
  if (value === undefined) return undefined;
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null) ||
      Reflect.ownKeys(value).length !== EDGES.length) throw new TypeError('Environment safe area requires four logical insets.');
  const result = {};
  for (const edge of EDGES) {
    const descriptor = Object.getOwnPropertyDescriptor(value, edge);
    if (!descriptor?.enumerable || !own(descriptor, 'value')) throw new TypeError('Environment safe area requires data insets.');
    const observed = value[edge];
    const n = typeof observed === 'number' && observed >= 0 ? Math.fround(observed) : NaN;
    if (!Object.is(observed, descriptor.value) || !Number.isFinite(n)) throw new TypeError('Invalid environment safe-area inset.');
    result[edge] = n || 0;
  }
  return Object.freeze(result);
}

const keys = Object.freeze({
  theme: declareKey('theme', undefined, value => value === undefined ? undefined : theme.derive(value)),
  locale: declareKey('locale', undefined, locale),
  direction: declareKey('direction', 'ltr', direction),
  contentScale: declareKey('contentScale', 1, scale),
  safeArea: declareKey('safeArea', undefined, safeArea),
  disabled: declareKey('disabled', false, boolean, true),
  readOnly: declareKey('readOnly', false, boolean, true),
  reducedMotion: declareKey('reducedMotion', false, boolean, true),
});
const root = opaque();
SCOPES.set(root, new Map());

/** Compiles a single opaque replacement; omission of a binding inherits. */
function bind(key, value) {
  const definition = requireKey(key);
  const binding = opaque();
  BINDINGS.set(binding, { key, value: definition.decode(value) });
  return binding;
}

/** Explicit reset to the key's declared default, subject to ancestor blocking policy. */
function reset(key) {
  const definition = requireKey(key);
  const binding = opaque();
  BINDINGS.set(binding, { key, value: definition.fallback });
  return binding;
}

/**
 * Derives a detached lexical scope. Effective values are flattened once; lookup
 * has no parent-chain walk, mutable global current scope, or per-node registry.
 * Equal effective replacements reuse the parent. Duplicate keys reject, and a
 * failed derivation cannot mutate existing scopes. Built-in blocking/reduced
 * motion flags are monotonic within a subtree; a child cannot clear ancestor true.
 */
function derive(parent, ...bindings) {
  const prior = requireScope(parent);
  if (bindings.length > MAX_BINDINGS) throw new RangeError('Environment binding budget exceeded.');
  let next = prior;
  const seen = new Set();
  for (const binding of bindings) {
    const entry = BINDINGS.get(binding);
    if (entry === undefined || seen.has(entry.key)) throw new TypeError('Invalid or duplicate environment binding.');
    const { key, value } = entry;
    seen.add(key);
    const definition = requireKey(key);
    const previous = prior.has(key) ? prior.get(key) : definition.fallback;
    const effective = definition.monotonic ? previous || value : value;
    if (Object.is(previous, effective)) continue;
    if (next === prior) next = new Map(prior);
    if (Object.is(effective, definition.fallback)) next.delete(key);
    else next.set(key, effective);
  }
  if (next.size > MAX_VALUES) throw new RangeError('Environment effective value budget exceeded.');
  if (next === prior) return parent;
  const scope = opaque();
  SCOPES.set(scope, next);
  return scope;
}

/** Reads a validated lexical value. Undefined is a valid explicit default, not an inferred native observation. */
function read(scope, key) {
  const values = requireScope(scope), definition = requireKey(key);
  return values.has(key) ? values.get(key) : definition.fallback;
}

/**
 * Runs a lexical composition using a derived scope, without a native wrapper.
 * Nested calls and exceptions cannot alter the parent or a sibling scope. The
 * callback receives the scope directly; consumers capture it through closures.
 * There is no ambient lookup, native subscription, or automatic prop injection.
 */
function provide(parent, bindings, compose) {
  if (!Array.isArray(bindings) || typeof compose !== 'function') throw new TypeError('Environment provider requires bindings and a composition.');
  if (bindings.length > MAX_BINDINGS) throw new RangeError('Environment binding budget exceeded.');
  const captured = new Array(bindings.length);
  for (let i = 0; i < captured.length; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(bindings, String(i));
    if (!descriptor?.enumerable || !own(descriptor, 'value')) throw new TypeError('Environment bindings must be dense data entries.');
    const value = bindings[i];
    if (value !== descriptor.value) throw new TypeError('Inconsistent environment binding.');
    captured[i] = value;
  }
  return compose(derive(parent, ...captured));
}

/**
 * Projects the common controlled policy for existing semantic controls. Local
 * true may further restrict an inherited scope; false never clears inherited true.
 * This is presentation/input intent, not action registration or native authority.
 */
function control(scope, local = {}) {
  requireScope(scope);
  if (local === null || typeof local !== 'object' ||
      (Object.getPrototypeOf(local) !== Object.prototype && Object.getPrototypeOf(local) !== null)) {
    throw new TypeError('Environment control policy requires a plain record.');
  }
  for (const key of Reflect.ownKeys(local)) {
    const descriptor = Object.getOwnPropertyDescriptor(local, key);
    if (!['disabled', 'readOnly', 'reducedMotion'].includes(key) || !descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError('Unknown or invalid environment control policy field.');
    }
  }
  const flag = name => {
    const value = own(local, name) ? local[name] : undefined;
    if (value !== undefined) boolean(value);
    return read(scope, keys[name]) || value === true;
  };
  return Object.freeze({ disabled: flag('disabled'), readOnly: flag('readOnly'), reducedMotion: flag('reducedMotion') });
}

/** Immutable lexical authoring context; native owners remain authoritative. */
export const environment = Object.freeze({ keys, root, key: (name, fallback, decode) => declareKey(name, fallback, decode),
  bind, reset, derive, read, provide, control });
