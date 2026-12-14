/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { color } from './paint.js';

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
const METRICS = ['controlHeight', 'rowHeight', 'controlPaddingX', 'controlGap'];
const INTERACTION = ['hoverAlpha', 'pressAlpha', 'disabledOpacity', 'focusRingWidth'];
const GROUPS = ['colors', 'spacing', 'radii', 'typography', 'densities', 'interaction', 'variables'];
const SCOPES = new WeakSet();
const VARIABLE_DEFINITIONS = new WeakMap();
const REFERENCES = new WeakMap();
const EMPTY_VARIABLES = Object.freeze(Object.create(null));
const MAX_VARIABLES = 256;
const REFERENCE_GROUPS = Object.freeze({ colors: COLORS, spacing: SPACING,
  radii: RADII, metrics: METRICS, interaction: INTERACTION, typography: TEXT_ROLES });
const EMPTY = Object.freeze({});
const own = (record, key) => Object.prototype.hasOwnProperty.call(record, key);
const field = (record, key) => own(record, key) ? record[key] : undefined;

function record(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  return value;
}

function checkFields(value, fields, label) {
  for (const key of Object.keys(record(value, label))) {
    if (!fields.includes(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
}

function mergeFields(base, patch, fields, read, label, required = fields) {
  if (patch === undefined && base !== undefined) return base;
  checkFields(patch, fields, label);
  let out = base;
  for (const key of Object.keys(patch)) {
    const raw = patch[key];
    if (raw === undefined) continue;
    const value = read(raw, key, base?.[key]);
    if (base !== undefined && Object.is(base[key], value)) continue;
    if (out === base) out = { ...base };
    if (value === undefined) delete out[key];
    else out[key] = value;
  }
  if (out === undefined) out = {};
  for (const key of required) {
    if (!own(out, key)) throw new TypeError(`Missing ${label} field: ${key}`);
  }
  return out === base ? base : Object.freeze(out);
}

function nativeFloat(value, key, positive = false) {
  if (typeof value !== 'number' || value < 0 || !Number.isFinite(Math.fround(value)) ||
      (positive && Math.fround(value) <= 0)) {
    throw new TypeError(`${key} must be a ${positive ? 'positive' : 'nonnegative'} finite native float.`);
  }
  return value === 0 ? 0 : value;
}

function size(value, key) { return nativeFloat(value, key); }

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

function textProfile(value, role, base) {
  const result = mergeFields(base, value, TEXT_FIELDS, textField, `Typography ${role}`, TEXT_REQUIRED);
  return base === undefined ? Object.freeze({ ...result, fontRole: role }) : result;
}

function densityMetric(value, key) {
  return nativeFloat(value, key, key === 'controlHeight' || key === 'rowHeight');
}

function densityProfile(value, name, base) {
  return mergeFields(base, value, METRICS, densityMetric, `Density ${name}`);
}

function interaction(value, key) {
  const result = nativeFloat(value, key);
  if (key !== 'focusRingWidth' && result > 1) throw new RangeError(`${key} must be in [0, 1].`);
  return result;
}

/** A reference is resolved against the effective scope, including density changes. */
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

function variableLiteral(value, name) {
  if (typeof value === 'string') return color.normalize(value, `Variable ${name}`);
  if (typeof value === 'boolean') return value;
  if (typeof value === 'number' && Number.isFinite(Math.fround(value))) return value === 0 ? 0 : value;
  throw new TypeError(`Invalid theme variable: ${name}`);
}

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

function resolveVariables(base, definitions, groups) {
  const prior = base?.variables ?? EMPTY_VARIABLES;
  let out = prior;
  for (const name of Object.keys(definitions)) {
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

function assemble(base, patch, density) {
  checkFields(patch, GROUPS, 'Theme');
  if (!DENSITIES.includes(density)) throw new TypeError(`Unknown density: ${density}`);
  const colors = mergeFields(base?.colors, field(patch, 'colors'), COLORS, color.normalize, 'Colors');
  const spacing = mergeFields(base?.spacing, field(patch, 'spacing'), SPACING, size, 'Spacing');
  const radii = mergeFields(base?.radii, field(patch, 'radii'), RADII, size, 'Radii');
  const typography = mergeFields(base?.typography, field(patch, 'typography'), TEXT_ROLES, textProfile, 'Typography');
  const densities = mergeFields(base?.densities, field(patch, 'densities'), DENSITIES, densityProfile, 'Densities');
  const interactions = mergeFields(base?.interaction, field(patch, 'interaction'), INTERACTION, interaction, 'Interaction');
  const definitions = variableDefinitions(base, field(patch, 'variables'));
  const groups = { colors, spacing, radii, typography, densities,
    density, metrics: densities[density], interaction: interactions };
  const variables = resolveVariables(base, definitions, groups);
  if (base && definitions === VARIABLE_DEFINITIONS.get(base) && colors === base.colors && spacing === base.spacing && radii === base.radii &&
      typography === base.typography && densities === base.densities &&
      interactions === base.interaction && density === base.density) return base;
  const scope = Object.freeze({ ...groups, variables });
  SCOPES.add(scope);
  VARIABLE_DEFINITIONS.set(scope, definitions);
  return scope;
}

function requireScope(scope) {
  if (!SCOPES.has(scope)) throw new TypeError('Expected a theme scope from this authoring module.');
}

function define(definition, density = 'regular') {
  return assemble(undefined, definition, density);
}

function derive(scope, overrides = EMPTY, density = undefined) {
  requireScope(scope);
  return assemble(scope, overrides, density === undefined ? scope.density : density);
}

function recipe(scope, factory) {
  requireScope(scope);
  if (typeof factory !== 'function') throw new TypeError('Theme recipe factory must be a function.');
  return ui.styleRecipe(factory(scope));
}

function modifier(scope, factory) {
  requireScope(scope);
  if (typeof factory !== 'function') throw new TypeError('Theme modifier factory must be a function.');
  return ui.styleModifier(factory(scope));
}

/** Explicit immutable authoring scopes. Compile recipes/modifiers when the scope changes. */
export const theme = Object.freeze({ define, derive, ref, recipe, modifier });
