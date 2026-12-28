/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { color } from './paint.js';
import { normalizeInteractionMotion } from './interaction.js';

const COLORS = [
  'background', 'surface', 'raised', 'field', 'border', 'muted', 'text',
  'accent', 'accentHover', 'accentPress', 'onAccent', 'danger', 'disabled',
  'control', 'controlMuted', 'disabledSurface', 'selected', 'focus',
];
const SPACING = ['xs', 'sm', 'md', 'lg', 'xl'];
const RADII = ['sm', 'md', 'lg', 'xl'];
const TEXT_ROLES = ['display', 'heading', 'body', 'action', 'label', 'identity', 'numeric', 'technical'];
const TEXT_FIELDS = ['fontSize', 'lineHeight', 'fontFamily', 'fontWeight', 'fontStyle'];
const TEXT_REQUIRED = ['fontSize', 'lineHeight'];
const DENSITIES = ['compact', 'regular', 'comfortable'];
const DENSITY_SET = new Set(DENSITIES);
const METRICS = ['controlHeight', 'rowHeight', 'controlPaddingX', 'controlGap'];
const INTERACTION = ['hoverAlpha', 'pressAlpha', 'disabledOpacity', 'focusRingWidth'];
const GROUPS = ['colors', 'spacing', 'radii', 'typography', 'densities', 'interaction', 'variables', 'motions'];
// Weak identity tables distinguish compiled scopes and reference tokens from detached lookalikes.
// They do not own any native resource or mounted component lifetime.
const SCOPES = new WeakSet();
const VARIABLE_DEFINITIONS = new WeakMap();
const REFERENCES = new WeakMap();
const EMPTY_VARIABLES = Object.freeze(Object.create(null));
const MAX_VARIABLES = 256;
const EMPTY_MOTIONS = Object.freeze(Object.create(null));
const MAX_MOTIONS = 256;
const REFERENCE_GROUPS = Object.freeze({ colors: COLORS, spacing: SPACING,
  radii: RADII, metrics: METRICS, interaction: INTERACTION, typography: TEXT_ROLES });
const EMPTY = Object.freeze({});
const own = (record, key) => Object.prototype.hasOwnProperty.call(record, key);
const field = (record, key) => own(record, key) ? record[key] : undefined;
const FIELD_SETS = new WeakMap();

function allowedFields(fields) {
  let set = FIELD_SETS.get(fields);
  if (set === undefined) {
    set = new Set(fields);
    FIELD_SETS.set(fields, set);
  }
  return set;
}

function record(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  return value;
}

function checkFields(value, fields, label) {
  const source = record(value, label);
  const allowed = allowedFields(fields);
  for (const key in source) {
    if (own(source, key) && !allowed.has(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
}

/**
 * Applies sparse own enumerable fields to a previously resolved group. Undefined
 * inherits; the decoder may return undefined to clear an optional field. Required
 * fields must exist after merging. Returns the original group if unchanged, else
 * a new frozen group. The base is never mutated.
 */
function mergeFields(base, patch, fields, read, label, required = fields) {
  if (patch === undefined && base !== undefined) return base;
  checkFields(patch, fields, label);
  let out = base;
  for (const key in patch) {
    if (!own(patch, key)) continue;
    const raw = patch[key];
    if (raw === undefined) continue;
    const value = read(raw, key, base?.[key]);
    if (base !== undefined && Object.is(base[key], value)) continue;
    if (out === base) out = { ...base };
    if (value === undefined) delete out[key];
    else out[key] = value;
  }
  if (out === undefined) out = {};
  for (let i = 0; i < required.length; i++) {
    const key = required[i];
    if (!own(out, key)) throw new TypeError(`Missing ${label} field: ${key}`);
  }
  return out === base ? base : Object.freeze(out);
}

/**
 * Validates a logical size or fraction against finite binary32 representation.
 * Positive values must remain positive after narrowing. Retains the authored
 * binary64 value (except signed zero) for subsequent canonical style lowering.
 */
function nativeFloat(value, key, positive = false) {
  if (typeof value !== 'number' || value < 0 || !Number.isFinite(Math.fround(value)) ||
      (positive && Math.fround(value) <= 0)) {
    throw new TypeError(`${key} must be a ${positive ? 'positive' : 'nonnegative'} finite native float.`);
  }
  return value === 0 ? 0 : value;
}

function size(value, key) { return nativeFloat(value, key); }

/** Decodes one typography field. Null removes an optional font override, not a required metric. */
function textField(value, key) {
  switch (key) {
    case 'fontSize':
    case 'lineHeight': return nativeFloat(value, key, true);
    case 'fontFamily':
      if (value === null) return undefined;
      if (typeof value === 'string' && value.trim().length) return value;
      break;
    case 'fontWeight':
      if (value === null) return undefined;
      if (Number.isInteger(value) && value >= 1 && value <= 1000) return value;
      break;
    case 'fontStyle':
      if (value === null) return undefined;
      if (value === 'normal' || value === 'italic' || value === 'oblique') return value;
      break;
  }
  throw new TypeError(`Invalid typography ${key}.`);
}

/** Resolves a role's positive font size/line height and optional font overrides, retaining its native fontRole. */
function textProfile(value, role, base) {
  const result = mergeFields(base, value, TEXT_FIELDS, textField, `Typography ${role}`, TEXT_REQUIRED);
  return base === undefined ? Object.freeze({ ...result, fontRole: role }) : result;
}

/** Control/row heights are positive logical units; horizontal padding and gap may be zero. */
function densityMetric(value, key) {
  return nativeFloat(value, key, key === 'controlHeight' || key === 'rowHeight');
}

function densityProfile(value, name, base) {
  return mergeFields(base, value, METRICS, densityMetric, `Density ${name}`);
}

/** Validates interaction opacity/alpha fractions in [0,1] or nonnegative logical focus-ring width. */
function interaction(value, key) {
  const result = nativeFloat(value, key);
  if (key !== 'focusRingWidth' && result > 1) throw new RangeError(`${key} must be in [0, 1].`);
  return result;
}

/**
 * Creates an opaque reference to a built-in token, resolved when a scope is assembled.
 * @param {string} group Built-in token group; metrics uses the effective density.
 * @param {string} key Declared role in that group.
 * @param {string} [metric] Required fontSize or lineHeight only for typography.
 * @returns {object} Frozen reference recognized by this module; not a resolved value or a native handle.
 * @throws {TypeError} For unknown groups, roles or incompatible metric selection.
 * References cannot point to custom variables or motion tokens.
 */
function ref(group, key, metric) {
  if (typeof group !== 'string' || !own(REFERENCE_GROUPS, group) ||
      typeof key !== 'string' || !REFERENCE_GROUPS[group].includes(key) ||
      (group === 'typography' ? !TEXT_REQUIRED.includes(metric) : metric !== undefined)) {
    throw new TypeError('Unknown theme token reference.');
  }
  const reference = Object.freeze(Object.create(null));
  REFERENCES.set(reference, { group, key, metric });
  return reference;
}

/** Decodes a custom variable literal: resolved alpha-first color, boolean or finite native-representable number. */
function variableLiteral(value, name) {
  if (typeof value === 'string') return color.normalize(value, `Variable ${name}`);
  if (typeof value === 'boolean') return value;
  if (typeof value === 'number' && Number.isFinite(Math.fround(value))) return value === 0 ? 0 : value;
  throw new TypeError(`Invalid theme variable: ${name}`);
}

/**
 * Resolves the definition map, retaining opaque references rather than their current values.
 * A child may replace only a declared name; undefined inherits in a child. Names
 * are bounded to 256 own enumerable nonblank string data entries. The returned
 * frozen map is shared if definitions are unchanged, independently of resolved values.
 */
function variableDefinitions(base, patch) {
  const prior = base ? VARIABLE_DEFINITIONS.get(base) : EMPTY_VARIABLES;
  if (patch === undefined) return prior;
  record(patch, 'Theme variables');
  const names = Reflect.ownKeys(patch);
  if (names.length > MAX_VARIABLES) throw new RangeError('Theme variable budget exceeded.');
  let out = prior;
  for (const name of names) {
    const descriptor = Object.getOwnPropertyDescriptor(patch, name);
    if (typeof name !== 'string' || !name.trim() || !descriptor.enumerable || !own(descriptor, 'value')) {
      throw new TypeError('Theme variables require nonblank enumerable string data fields.');
    }
    if (base && !own(prior, name)) throw new TypeError(`Unknown theme variable: ${name}`);
    const raw = descriptor.value;
    if (raw === undefined && base) continue;
    const value = REFERENCES.has(raw) ? raw : variableLiteral(raw, name);
    if (own(prior, name) && Object.is(prior[name], value)) continue;
    if (out === prior) out = Object.assign(Object.create(null), prior);
    out[name] = value;
  }
  return out === prior ? prior : Object.freeze(out);
}

/**
 * Resolves literals and built-in references using the effective token groups and density.
 * Rejects a kind change in a child; shares the previous frozen value map if every
 * resolved value is equal. Definition identity remains separately significant for future derives.
 */
function resolveVariables(base, definitions, groups) {
  const prior = base?.variables ?? EMPTY_VARIABLES;
  let out = prior;
  for (const name in definitions) {
    if (!own(definitions, name)) continue;
    const raw = definitions[name], reference = REFERENCES.get(raw);
    const value = reference === undefined ? raw : reference.group === 'typography'
      ? groups.typography[reference.key][reference.metric] : groups[reference.group][reference.key];
    if (own(prior, name)) {
      if (typeof value !== typeof prior[name]) throw new TypeError(`Theme variable kind cannot change: ${name}`);
      if (Object.is(prior[name], value)) continue;
    }
    if (out === prior) out = Object.assign(Object.create(null), prior);
    out[name] = value;
  }
  return out === prior ? prior : Object.freeze(out);
}

/**
 * Merges named retained-interaction transitions. Unlike scalar variables these
 * are complete duration/easing values, not token references. A child may replace
 * existing names only; omitted/undefined entries inherit. Equal normalized pairs
 * reuse their predecessors, including when a shorthand and explicit default agree.
 * @param {object|undefined} base Previous validated scope, absent at root definition.
 * @param {object|undefined} patch Up to 256 own enumerable nonblank string data entries.
 * @returns {object} Frozen null-prototype map containing frozen transition pairs.
 * @throws {TypeError} For malformed names/records, undeclared child names or invalid transitions.
 * @throws {RangeError} If the entry budget is exceeded.
 */
function motionTokens(base, patch) {
  const prior = base?.motions ?? EMPTY_MOTIONS;
  if (patch === undefined) return prior;
  record(patch, 'Theme motions');
  const names = Reflect.ownKeys(patch);
  if (names.length > MAX_MOTIONS) throw new RangeError('Theme motion token budget exceeded.');
  let out = prior;
  for (const name of names) {
    const descriptor = Object.getOwnPropertyDescriptor(patch, name);
    if (typeof name !== 'string' || !name.trim() || !descriptor?.enumerable || !own(descriptor, 'value')) {
      throw new TypeError('Theme motions require nonblank enumerable string data fields.');
    }
    if (base && !own(prior, name)) throw new TypeError(`Unknown theme motion token: ${name}`);
    // Preserve tracked snapshot reads when a producer supplies the declaration from host props.
    const raw = patch[name];
    if (raw === undefined && base) continue;
    const value = normalizeInteractionMotion(raw, name);
    const previous = prior[name];
    if (previous !== undefined && previous.durationMs === value.durationMs && previous.easing === value.easing) continue;
    if (out === prior) out = Object.assign(Object.create(null), prior);
    out[name] = value;
  }
  return out === prior ? prior : Object.freeze(out);
}

/**
 * Constructs one immutable effective scope, or returns its parent if all groups,
 * density and variable definitions are unchanged. Validates before publishing its
 * identity; no global theme is installed and no existing scope is changed.
 */
function assemble(base, patch, density) {
  checkFields(patch, GROUPS, 'Theme');
  if (!DENSITY_SET.has(density)) throw new TypeError(`Unknown density: ${density}`);
  const colors = mergeFields(base?.colors, field(patch, 'colors'), COLORS, color.normalize, 'Colors');
  const spacing = mergeFields(base?.spacing, field(patch, 'spacing'), SPACING, size, 'Spacing');
  const radii = mergeFields(base?.radii, field(patch, 'radii'), RADII, size, 'Radii');
  const typography = mergeFields(base?.typography, field(patch, 'typography'), TEXT_ROLES, textProfile, 'Typography');
  const densities = mergeFields(base?.densities, field(patch, 'densities'), DENSITIES, densityProfile, 'Densities');
  const interactions = mergeFields(base?.interaction, field(patch, 'interaction'), INTERACTION, interaction, 'Interaction');
  const definitions = variableDefinitions(base, field(patch, 'variables'));
  const motions = motionTokens(base, field(patch, 'motions'));
  const groups = { colors, spacing, radii, typography, densities,
    density, metrics: densities[density], interaction: interactions, motions };
  const variables = resolveVariables(base, definitions, groups);
  if (base && definitions === VARIABLE_DEFINITIONS.get(base) && colors === base.colors && spacing === base.spacing && radii === base.radii &&
      typography === base.typography && densities === base.densities &&
      interactions === base.interaction && motions === base.motions && density === base.density) return base;
  const scope = Object.freeze({ ...groups, variables });
  SCOPES.add(scope);
  VARIABLE_DEFINITIONS.set(scope, definitions);
  return scope;
}

/** Rejects detached, copied or foreign module scope objects; scope identity is local authoring provenance. */
function requireScope(scope) {
  if (!SCOPES.has(scope)) throw new TypeError('Expected a theme scope from this authoring module.');
}

/**
 * Creates a complete immutable theme scope from authored token groups.
 * @param {object} definition Required palette, spacing, radii, typography, density and interaction groups;
 * optional custom variables and named retained-interaction motions.
 * @param {string} [density='regular'] Effective density profile.
 * @returns {object} Resolved scope; token groups are frozen and detached from the authored records.
 * @throws {TypeError} For missing required values, unknown fields, invalid tokens or density.
 * @throws {RangeError} For out-of-range alpha or exceeded custom token budgets.
 */
function define(definition, density = 'regular') {
  return assemble(undefined, definition, density);
}

/**
 * Derives a nested scope without modifying its parent.
 * @param {object} scope Validated scope from this module.
 * @param {object} [overrides] Sparse token replacements; undefined inherits. Only optional
 * font fields accept null to clear; custom variables and motions retain their declared names.
 * @param {string} [density] Effective density, inherited when omitted.
 * @returns {object} Parent if unchanged, otherwise a new scope sharing unchanged groups and profiles.
 * @throws {TypeError} For an unknown scope, invalid override or custom variable kind change.
 * @throws {RangeError} For invalid alpha or exceeded token budgets.
 */
function derive(scope, overrides = EMPTY, density = undefined) {
  requireScope(scope);
  return assemble(scope, overrides, density === undefined ? scope.density : density);
}

/**
 * Evaluates a recipe factory synchronously for the supplied effective scope and
 * delegates its result to ui.styleRecipe. The factory runs once per call, not on
 * later recipe selection. Recompile when the scope changes; no subscription or cache.
 * @throws {TypeError} For an unknown scope, non-function factory or invalid recipe.
 */
function recipe(scope, factory) {
  requireScope(scope);
  if (typeof factory !== 'function') throw new TypeError('Theme recipe factory must be a function.');
  return ui.styleRecipe(factory(scope));
}

/**
 * Evaluates a style factory synchronously and compiles its sparse result through
 * ui.styleModifier. The returned modifier is tied to these resolved values, not
 * future theme changes. Factory errors propagate to the caller.
 * @throws {TypeError} For an unknown scope, non-function factory or invalid style.
 */
function modifier(scope, factory) {
  requireScope(scope);
  if (typeof factory !== 'function') throw new TypeError('Theme modifier factory must be a function.');
  return ui.styleModifier(factory(scope));
}

const MAX_RESOLVE_DEPTH = 64;

function tokenValue(scope, reference) {
  if (reference.group === 'metrics') return scope.metrics[reference.key];
  if (reference.group === 'typography') {
    return scope.typography[reference.key][reference.metric];
  }
  return scope[reference.group][reference.key];
}

function resolveEntry(scope, value, depth, ancestors, label) {
  if (depth > MAX_RESOLVE_DEPTH) throw new RangeError('Theme value nesting limit exceeded.');
  if (value === null || (typeof value !== 'object' && typeof value !== 'function')) return value;
  if (typeof value === 'function') throw new TypeError(`${label} must not contain functions.`);
  const reference = REFERENCES.get(value);
  if (reference !== undefined) return tokenValue(scope, reference);
  if (ancestors.has(value)) throw new TypeError(`${label} must not contain cycles.`);
  ancestors.add(value);
  try {
    if (Array.isArray(value)) {
      const length = Object.getOwnPropertyDescriptor(value, 'length')?.value;
      if (!Number.isSafeInteger(length) || Reflect.ownKeys(value).length !== length + 1) {
        throw new TypeError(`${label} arrays require dense indexed data entries.`);
      }
      const out = new Array(length);
      for (let i = 0; i < length; i++) {
        const descriptor = Object.getOwnPropertyDescriptor(value, String(i));
        if (!descriptor?.enumerable || !Object.hasOwn(descriptor, 'value')) {
          throw new TypeError(`${label} arrays require dense indexed data entries.`);
        }
        const observed = value[i];
        if ((descriptor.value === null || typeof descriptor.value !== 'object') &&
            !Object.is(observed, descriptor.value)) {
          throw new TypeError(`${label} contains an inconsistent array entry at ${i}.`);
        }
        out[i] = resolveEntry(scope, observed, depth + 1, ancestors, label);
      }
      return Object.freeze(out);
    }
    const prototype = Object.getPrototypeOf(value);
    if (prototype !== Object.prototype && prototype !== null) {
      throw new TypeError(`${label} requires plain records or token references.`);
    }
    const keys = Reflect.ownKeys(value);
    const out = {};
    for (const key of keys) {
      const descriptor = Object.getOwnPropertyDescriptor(value, key);
      if (typeof key !== 'string' || !descriptor?.enumerable || !Object.hasOwn(descriptor, 'value')) {
        throw new TypeError(`${label} requires own enumerable string data fields.`);
      }
      const observed = value[key];
      if ((descriptor.value === null || typeof descriptor.value !== 'object') &&
          !Object.is(observed, descriptor.value)) {
        throw new TypeError(`${label} contains an inconsistent field: ${key}.`);
      }
      const resolved = resolveEntry(scope, observed, depth + 1, ancestors, label);
      if (key === '__proto__') {
        Object.defineProperty(out, key, { value: resolved, enumerable: true, writable: false, configurable: false });
      } else {
        out[key] = resolved;
      }
    }
    return Object.freeze(out);
  } finally {
    ancestors.delete(value);
  }
}

/**
 * Resolves built-in token references recursively inside a style or descriptor value.
 * Only plain records and dense arrays are cloned; accessors, custom prototypes, cycles
 * and nesting beyond the fixed bound are rejected. Inputs are never mutated.
 * @param {object} scope Validated effective scope from this module.
 * @param {*} value Value which may contain references created by theme.ref.
 * @returns {*} Frozen resolved value using the same shape as the input.
 * @throws {TypeError} For an unknown scope, foreign object or malformed/cyclic value.
 * @throws {RangeError} If nesting exceeds the declared limit.
 */
function resolve(scope, value) {
  requireScope(scope);
  return resolveEntry(scope, value, 0, new Set(), 'Theme value');
}

/**
 * Immutable explicit authoring scopes for token resolution and retained style compilation.
 * No implicit scope discovery, native registration, model mutation or animation clock is provided.
 * Motion tokens may be passed directly to interaction.motionProfile/source or control definitions;
 * reduced-motion selection remains the responsibility of those contracts and their host inputs.
 */
export const theme = Object.freeze({ define, derive, ref, resolve, recipe, modifier });
