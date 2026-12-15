/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';

const MAX_RULES = 256, MAX_TERMS = 32, MAX_ANCESTORS = 64;
const EMPTY = Object.freeze(Object.create(null));
const NOOP = node => node;
const SIMPLE_SELECTOR_FIELDS = ['classes', 'states', 'scope'];
const CONTEXT_FIELDS = ['classes', 'states', 'scopes'];
const PREPARED_CONTEXT_FIELDS = ['classes', 'scopes', 'ancestors'];
const own = (value, key) => Object.hasOwn(value, key);
const field = (value, key) => own(value, key) ? value[key] : undefined;

function record(value, label, allowed) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  for (const key of Reflect.ownKeys(value)) {
    const descriptor = Object.getOwnPropertyDescriptor(value, key);
    if (typeof key !== 'string' || !key.trim() || !descriptor.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`${label} requires nonblank enumerable string data fields.`);
    }
    if (allowed !== undefined && !allowed.includes(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}

function list(value, limit, label) {
  if (!Array.isArray(value)) throw new TypeError(`${label} must be an array.`);
  if (value.length > limit) throw new RangeError(`${label} exceeds ${limit} entries.`);
  const result = [];
  for (let i = 0; i < value.length; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(value, String(i));
    if (descriptor === undefined || !descriptor.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`${label} requires dense data entries.`);
    }
    result.push(descriptor.value);
  }
  return result;
}

function token(value, label) {
  if (typeof value !== 'string' || !value.length || /\s/u.test(value)) {
    throw new TypeError(`${label} must be a nonblank token without whitespace.`);
  }
  return value;
}

function tokens(value, label) {
  const result = new Set();
  if (value === undefined) return result;
  for (const entry of list(value, MAX_TERMS, label)) {
    const name = token(entry, label);
    if (result.has(name)) throw new TypeError(`Duplicate ${label} token: ${name}`);
    result.add(name);
  }
  return result;
}

function states(value, label) {
  const result = new Map();
  if (value === undefined) return result;
  const keys = Object.keys(record(value, label));
  if (keys.length > MAX_TERMS) throw new RangeError(`${label} exceeds ${MAX_TERMS} entries.`);
  for (const key of keys) {
    token(key, label);
    const state = value[key];
    if (typeof state !== 'boolean') throw new TypeError(`${label}.${key} must be boolean.`);
    result.set(key, state);
  }
  return result;
}

function simpleSelector(value, label, allowed = SIMPLE_SELECTOR_FIELDS) {
  record(value, label, allowed);
  const classes = tokens(field(value, 'classes'), `${label} classes`);
  const requiredStates = states(field(value, 'states'), `${label} states`);
  const rawScope = field(value, 'scope');
  const scope = rawScope === undefined ? undefined : token(rawScope, `${label} scope`);
  return { classes, states: requiredStates, scope,
    specificity: classes.size + requiredStates.size + (scope === undefined ? 0 : 1) };
}

function simpleContext(value, label, allowed = CONTEXT_FIELDS) {
  record(value, label, allowed);
  return { classes: tokens(field(value, 'classes'), `${label} classes`),
    states: states(field(value, 'states'), `${label} states`),
    scopes: tokens(field(value, 'scopes'), `${label} scopes`) };
}

function matchesStructure(selector, context) {
  if (selector.scope !== undefined && !context.scopes.has(selector.scope)) return false;
  for (const name of selector.classes) if (!context.classes.has(name)) return false;
  return true;
}

function matchesStates(selector, observed) {
  // An omitted state is unknown, not an explicit false observation.
  for (const [name, required] of selector.states) if (observed.get(name) !== required) return false;
  return true;
}

function matches(selector, context) {
  return matchesStructure(selector, context) && matchesStates(selector, context.states);
}

function ancestorContexts(context) {
  const raw = field(context, 'ancestors');
  return raw === undefined ? [] : list(raw, MAX_ANCESTORS, 'Ancestor contexts')
    .map((entry, index) => simpleContext(entry, `Ancestor ${index}`));
}

function matchesAncestor(rule, ancestors) {
  return rule.ancestor === undefined || ancestors.some(ancestor => matches(rule.ancestor, ancestor));
}

function orderedModifier(selected) {
  // Retain ordered layers until the shared lowering, including explicit resets.
  return selected.length === 0 ? NOOP : node => ui.modify(node, ...selected);
}

function prepare(compiled, context) {
  const self = simpleContext(context, 'Prepared cascade context', PREPARED_CONTEXT_FIELDS);
  const ancestors = ancestorContexts(context);
  const eligible = compiled.filter(rule => matchesStructure(rule.self, self) && matchesAncestor(rule, ancestors));
  const membership = new Uint8Array(eligible.length);
  let current = NOOP;
  return (observations = EMPTY) => {
    // Validate the entire observation before changing the cached selection.
    const observed = states(observations, 'Cascade states');
    let changed = false;
    for (let i = 0; i < eligible.length; i++) {
      const matched = matchesStates(eligible[i].self, observed) ? 1 : 0;
      if (membership[i] !== matched) {
        membership[i] = matched;
        changed = true;
      }
    }
    if (!changed) return current;
    const selected = [];
    for (let i = 0; i < eligible.length; i++) {
      if (membership[i]) selected.push(eligible[i].modifier);
    }
    current = orderedModifier(selected);
    return current;
  };
}

/** Compiles class/state/scope selectors into canonical, root-preserving style modifiers.
 * Contexts are supplied by the authoring caller; selection never traverses native nodes. */
function define(rules) {
  const compiled = list(rules, MAX_RULES, 'Cascade rules').map((rule, order) => {
    record(rule, `Rule ${order}`, ['when', 'style']);
    const when = field(rule, 'when');
    const self = simpleSelector(when, `Rule ${order} selector`, [...SIMPLE_SELECTOR_FIELDS, 'ancestor']);
    const rawAncestor = field(when, 'ancestor');
    const ancestor = rawAncestor === undefined ? undefined : simpleSelector(rawAncestor, `Rule ${order} ancestor`);
    const style = record(field(rule, 'style'), `Rule ${order} style`);
    return { self, ancestor, order, specificity: self.specificity + (ancestor?.specificity ?? 0),
      modifier: ui.styleModifier(style) };
  });
  compiled.sort((a, b) => a.specificity - b.specificity || a.order - b.order);
  const resolve = (context = EMPTY) => {
    const self = simpleContext(context, 'Cascade context', [...CONTEXT_FIELDS, 'ancestors']);
    const ancestors = ancestorContexts(context);
    const selected = [];
    for (const rule of compiled) {
      if (matches(rule.self, self) && matchesAncestor(rule, ancestors)) selected.push(rule.modifier);
    }
    return orderedModifier(selected);
  };
  resolve.prepare = (context = EMPTY) => prepare(compiled, context);
  return Object.freeze(resolve);
}

export const styleCascade = Object.freeze({ define });
