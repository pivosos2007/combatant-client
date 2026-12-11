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
const GROUPS = ['colors', 'spacing', 'radii', 'typography', 'densities', 'interaction'];
const SCOPES = new WeakSet();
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

function assemble(base, patch, density) {
  checkFields(patch, GROUPS, 'Theme');
  if (!DENSITIES.includes(density)) throw new TypeError(`Unknown density: ${density}`);
  const colors = mergeFields(base?.colors, field(patch, 'colors'), COLORS, color.normalize, 'Colors');
  const spacing = mergeFields(base?.spacing, field(patch, 'spacing'), SPACING, size, 'Spacing');
  const radii = mergeFields(base?.radii, field(patch, 'radii'), RADII, size, 'Radii');
  const typography = mergeFields(base?.typography, field(patch, 'typography'), TEXT_ROLES, textProfile, 'Typography');
  const densities = mergeFields(base?.densities, field(patch, 'densities'), DENSITIES, densityProfile, 'Densities');
  const interactions = mergeFields(base?.interaction, field(patch, 'interaction'), INTERACTION, interaction, 'Interaction');
  if (base && colors === base.colors && spacing === base.spacing && radii === base.radii &&
      typography === base.typography && densities === base.densities &&
      interactions === base.interaction && density === base.density) return base;
  const scope = Object.freeze({ colors, spacing, radii, typography, densities,
    density, metrics: densities[density], interaction: interactions });
  SCOPES.add(scope);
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
export const theme = Object.freeze({ define, derive, recipe, modifier });
