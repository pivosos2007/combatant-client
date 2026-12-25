/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { nativeDimension, compileSizeBounds, containsSize } from './layout-size.js';
import { theme } from './theme.js';

// Bounds apply to each detached declaration/context, not to the native tree.
const MAX_RULES = 256, MAX_TERMS = 32, MAX_ANCESTORS = 64;
const NODE_TYPES = new Set(ui.contract.nodeTypes);
const EMPTY = Object.freeze(Object.create(null));
const NOOP = node => node;
const SIMPLE_SELECTOR_FIELDS = ['type', 'classes', 'states', 'scope', 'size'];
const CONTEXT_FIELDS = ['type', 'classes', 'states', 'scopes', 'size'];
const SIZE_FIELDS = ['width', 'height'];
const SIZE_BOUND_FIELDS = ['minWidth', 'maxWidth', 'minHeight', 'maxHeight'];
const PREPARED_CONTEXT_FIELDS = ['type', 'classes', 'scopes', 'ancestors'];
const RULE_SELF_FIELDS = [...SIMPLE_SELECTOR_FIELDS, 'parent', 'ancestor'];
const CONTEXT_WITH_ANCESTORS_FIELDS = [...CONTEXT_FIELDS, 'ancestors'];
const CASCADE_OPTION_FIELDS = ['theme'];
const RULE_FIELDS = ['when', 'style'];
const EMPTY_TOKENS = new Set();
const EMPTY_STATES = new Map();
const EMPTY_LIST = Object.freeze([]);
const FIELD_SETS = new WeakMap();
const own = (value, key) => Object.hasOwn(value, key);
const field = (value, key) => own(value, key) ? value[key] : undefined;

/** Validates the own-field envelope without invoking ordinary property getters.
 * Returns the original record so subsequent value reads can be tracked. */
function allowedFields(allowed) {
  let set = FIELD_SETS.get(allowed);
  if (set === undefined) {
    set = new Set(allowed);
    FIELD_SETS.set(allowed, set);
  }
  return set;
}

function record(value, label, allowed) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  const allowedSet = allowed === undefined ? undefined : allowedFields(allowed);
  for (const key of Reflect.ownKeys(value)) {
    const descriptor = Object.getOwnPropertyDescriptor(value, key);
    if (typeof key !== 'string' || !key.trim() || !descriptor.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`${label} requires nonblank enumerable string data fields.`);
    }
    if (allowedSet !== undefined && !allowedSet.has(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}

/** Copies dense indexed data entries after checking their descriptors.
 * Reads through the supplied array to preserve tracked dependencies.
 * @throws {TypeError} For nonarrays, missing/accessor slots or inconsistent scalar reads.
 * @throws {RangeError} If the captured length exceeds the supplied bound. */
function list(value, limit, label) {
  if (!Array.isArray(value)) throw new TypeError(`${label} must be an array.`);
  const length = value.length;
  if (!Number.isSafeInteger(length) || length < 0 || length > limit) throw new RangeError(`${label} exceeds ${limit} entries.`);
  const result = new Array(length);
  for (let i = 0; i < length; i++) {
    const descriptor = Object.getOwnPropertyDescriptor(value, String(i));
    if (descriptor === undefined || !descriptor.enumerable || !own(descriptor, 'value')) {
      throw new TypeError(`${label} requires dense data entries.`);
    }
    // Descriptor reads alone do not reach the V8 dependency tracker. Validate
    // the slot first, then read the live value through its tracked proxy. Object
    // values may be wrapped by the tracker; validate those at the consuming parser.
    const observed = value[i];
    const raw = descriptor.value;
    if ((raw === null || typeof raw !== 'object') && !Object.is(observed, raw)) {
      throw new TypeError(`${label} contains an inconsistent entry at ${i}.`);
    }
    result[i] = observed;
  }
  return result;
}

function token(value, label) {
  if (typeof value !== 'string' || !value.length || /\s/u.test(value)) {
    throw new TypeError(`${label} must be a nonblank token without whitespace.`);
  }
  return value;
}

/** Compiles distinct whitespace-free names; an omitted list imposes no terms. */
function tokens(value, label) {
  if (value === undefined) return EMPTY_TOKENS;
  const entries = list(value, MAX_TERMS, label);
  const result = new Set();
  for (let i = 0; i < entries.length; i++) {
    const name = token(entries[i], label);
    if (result.has(name)) throw new TypeError(`Duplicate ${label} token: ${name}`);
    result.add(name);
  }
  return result;
}

/** Copies explicit Boolean observations; missing names remain unknown. */
function states(value, label) {
  if (value === undefined) return EMPTY_STATES;
  const source = record(value, label);
  let count = 0;
  for (const key in source) {
    if (own(source, key) && ++count > MAX_TERMS) throw new RangeError(`${label} exceeds ${MAX_TERMS} entries.`);
  }
  if (count === 0) return EMPTY_STATES;
  const result = new Map();
  for (const key in source) {
    if (!own(source, key)) continue;
    token(key, label);
    const state = source[key];
    if (typeof state !== 'boolean') throw new TypeError(`${label}.${key} must be boolean.`);
    result.set(key, state);
  }
  return result;
}

/** Returns an optional canonical native kind, without applying JSX aliases.
 * @throws {TypeError} If a supplied kind is absent from the shared node contract. */
function nodeType(value, label) {
  if (value !== undefined && !NODE_TYPES.has(value)) {
    throw new TypeError(`${label} must be a canonical UI node type.`);
  }
  return value;
}

/** Compiles a size predicate with the same half-open binary32 intervals as layout.adaptive. */
function sizePredicate(value, label) {
  if (value === undefined) return undefined;
  record(value, label, SIZE_BOUND_FIELDS);
  return compileSizeBounds(field(value, 'minWidth'), field(value, 'maxWidth'),
    field(value, 'minHeight'), field(value, 'maxHeight'), label);
}

/** Captures a complete available-size observation, not a reference to native geometry. */
function sizeObservation(value, label) {
  if (value === undefined) return undefined;
  record(value, label, SIZE_FIELDS);
  return [nativeDimension(field(value, 'width'), `${label} width`),
    nativeDimension(field(value, 'height'), `${label} height`)];
}

/** Missing observations do not satisfy a size predicate. Unconditional rules ignore size. */
function matchesSize(selector, size) {
  return selector.size === undefined ||
    (size !== undefined && containsSize(selector.size, 0, size[0], size[1]));
}

/** Compiles one conjunction and its two specificity ranks. Size is a conditional filter, not specificity. */
function simpleSelector(value, label, allowed = SIMPLE_SELECTOR_FIELDS) {
  record(value, label, allowed);
  const type = nodeType(field(value, 'type'), `${label} type`);
  const classes = tokens(field(value, 'classes'), `${label} classes`);
  const requiredStates = states(field(value, 'states'), `${label} states`);
  const rawScope = field(value, 'scope');
  const scope = rawScope === undefined ? undefined : token(rawScope, `${label} scope`);
  return { type, classes, states: requiredStates, scope,
    size: sizePredicate(field(value, 'size'), `${label} size`),
    specificity: classes.size + requiredStates.size + (scope === undefined ? 0 : 1),
    typeSpecificity: type === undefined ? 0 : 1 };
}

/** Copies the caller's current structural and state observations; no native traversal. */
function simpleContext(value, label, allowed = CONTEXT_FIELDS) {
  record(value, label, allowed);
  return { type: nodeType(field(value, 'type'), `${label} type`),
    classes: tokens(field(value, 'classes'), `${label} classes`),
    states: states(field(value, 'states'), `${label} states`),
    scopes: tokens(field(value, 'scopes'), `${label} scopes`),
    size: sizeObservation(field(value, 'size'), `${label} size`) };
}

function matchesStructure(selector, context) {
  if (selector.type !== undefined && selector.type !== context.type) return false;
  if (selector.scope !== undefined && !context.scopes.has(selector.scope)) return false;
  const classes = selector.classes;
  if (classes.size === 0) return true;
  const contextClasses = context.classes;
  for (const name of classes) if (!contextClasses.has(name)) return false;
  return true;
}

function matchesStates(selector, observed) {
  // An omitted state is unknown, not an explicit false observation.
  const required = selector.states;
  if (required.size === 0) return true;
  for (const name of required.keys()) if (observed.get(name) !== required.get(name)) return false;
  return true;
}

function matches(selector, context) {
  return matchesStructure(selector, context) && matchesStates(selector, context.states) && matchesSize(selector, context.size);
}

/** Captures the nearest-first chain supplied by the caller, excluding self. */
function ancestorContexts(context) {
  const raw = field(context, 'ancestors');
  if (raw === undefined) return EMPTY_LIST;
  const entries = list(raw, MAX_ANCESTORS, 'Ancestor contexts');
  const result = new Array(entries.length);
  for (let i = 0; i < entries.length; i++) {
    result[i] = simpleContext(entries[i], `Ancestor ${i}`);
  }
  return result;
}

function matchesAncestors(rule, ancestors) {
  // The explicit ancestor list is nearest-first. A direct-parent requirement
  // never falls through to a grandparent; the independent ancestor term may.
  if (rule.parent !== undefined && (ancestors.length === 0 || !matches(rule.parent, ancestors[0]))) return false;
  if (rule.ancestor !== undefined) {
    let found = false;
    for (let i = 0; i < ancestors.length; i++) {
      if (matches(rule.ancestor, ancestors[i])) { found = true; break; }
    }
    if (!found) return false;
  }
  return true;
}

/** Captures ordered style layers; subsequent selections cannot mutate this modifier.
 * An empty selection preserves the input node reference. */
function orderedModifier(selected) {
  // Retain ordered layers until the shared lowering, including explicit resets.
  return selected.length === 0 ? NOOP : node => ui.modify(node, ...selected);
}

/** Captures structural eligibility once, including ancestor states and sizes.
 * The returned selector accepts complete current-node Boolean and optional size
 * observations, reusing its last modifier while membership is unchanged.
 * An invalid observation leaves membership intact. Reprepare when captured inputs change. */
function prepare(compiled, context) {
  const self = simpleContext(context, 'Prepared cascade context', PREPARED_CONTEXT_FIELDS);
  const ancestors = ancestorContexts(context);
  const eligible = [];
  for (let i = 0; i < compiled.length; i++) {
    const rule = compiled[i];
    if (matchesStructure(rule.self, self) && matchesAncestors(rule, ancestors)) eligible.push(rule);
  }
  const membership = new Uint8Array(eligible.length);
  let current = NOOP;
  return (observations = EMPTY, size = undefined) => {
    // Validate both observations before changing the cached selection.
    const observed = states(observations, 'Cascade states');
    const extent = sizeObservation(size, 'Cascade size');
    let changed = false;
    for (let i = 0; i < eligible.length; i++) {
      const rule = eligible[i].self;
      const matched = matchesStates(rule, observed) && matchesSize(rule, extent) ? 1 : 0;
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

/**
 * Compiles bounded rules into ordered, root-preserving style modifiers.
 * Class, state and scope terms form the primary specificity rank; native type
 * terms form the secondary rank. Size predicates do not contribute specificity.
 * Declaration order resolves equal ranks.
 * The caller supplies complete context snapshots, including canonical node types
 * when required by a selector. Selection does not inspect the eventual target node.
 * @param {ReadonlyArray<object>} rules up to 256 selector/style pairs
 * @param {object} [options] Optional theme scope resolved for built-in token references in rule styles.
 * @returns {Function} a frozen resolver with a prepared-context selection method
 * @throws {TypeError} for invalid selectors, options, theme values or style declarations
 * @throws {RangeError} for declarations beyond their bounds
 */
function define(rules, options) {
  const optionsRecord = options === undefined ? EMPTY : record(options, 'Cascade options', CASCADE_OPTION_FIELDS);
  const themeScope = field(optionsRecord, 'theme');
  if (themeScope !== undefined) theme.resolve(themeScope, EMPTY);
  const ruleList = list(rules, MAX_RULES, 'Cascade rules');
  const compiled = new Array(ruleList.length);
  for (let order = 0; order < ruleList.length; order++) {
    const rule = ruleList[order];
    record(rule, `Rule ${order}`, RULE_FIELDS);
    const when = field(rule, 'when');
    const self = simpleSelector(when, `Rule ${order} selector`, RULE_SELF_FIELDS);
    const rawParent = field(when, 'parent');
    const parent = rawParent === undefined ? undefined : simpleSelector(rawParent, `Rule ${order} parent`);
    const rawAncestor = field(when, 'ancestor');
    const ancestor = rawAncestor === undefined ? undefined : simpleSelector(rawAncestor, `Rule ${order} ancestor`);
    const authoredStyle = field(rule, 'style');
    const style = record(themeScope === undefined ? authoredStyle : theme.resolve(themeScope, authoredStyle),
      `Rule ${order} style`);
    compiled[order] = { self, parent, ancestor, order,
      specificity: self.specificity + (parent?.specificity ?? 0) + (ancestor?.specificity ?? 0),
      typeSpecificity: self.typeSpecificity + (parent?.typeSpecificity ?? 0) + (ancestor?.typeSpecificity ?? 0),
      modifier: ui.styleModifier(style) };
  }
  // A class/state/scope term outranks any number of type terms, as in CSS.
  compiled.sort((a, b) => a.specificity - b.specificity ||
    a.typeSpecificity - b.typeSpecificity || a.order - b.order);
  const resolve = (context = EMPTY) => {
    const self = simpleContext(context, 'Cascade context', CONTEXT_WITH_ANCESTORS_FIELDS);
    const ancestors = ancestorContexts(context);
    const selected = [];
    for (const rule of compiled) {
      if (matches(rule.self, self) && matchesAncestors(rule, ancestors)) selected.push(rule.modifier);
    }
    return orderedModifier(selected);
  };
  resolve.prepare = (context = EMPTY) => prepare(compiled, context);
  return Object.freeze(resolve);
}

/** Detached style selection over explicit snapshots using the shared modifier pipeline. */
export const styleCascade = Object.freeze({ define });
