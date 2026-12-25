/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

// These four channels are produced by native input; authored values cannot replace them.
const NATIVE_SIGNALS = ['hover', 'press', 'focus', 'focusVisible'];
const LEGACY_SIGNALS = ['hovered', 'pressed', 'focused', 'focus-visible'];
const EASINGS = new Set(['linear', 'smoothstep', 'ease-in-cubic', 'ease-out-cubic',
  'ease-in-out-cubic', 'ease-in-back', 'ease-out-back']);
const DEFAULT_EASING = 'ease-out-cubic';
const MAX_DURATION = 16777216; // All integer milliseconds up to 2^24 survive native float conversion.
const ZERO_MOTION = Object.freeze({ durationMs: 0, easing: DEFAULT_EASING });
const SOURCE_FIELDS = ['values', 'motions', 'reducedMotion'];
const MOTION_PROFILE_FIELDS = ['motions', 'signals'];
const COLOR_FIELDS = ['base', 'mix', 'mixBase', 'mixTerms', 'alphaBase', 'alphaTerms'];
const TARGETS = ['fill', 'stroke', 'color', 'textGlowColor', 'shadowColor', 'rippleColor'];
const VISUAL_FIELDS = Object.freeze(['source', ...TARGETS]);
const LEGACY_SIGNAL_SET = new Set(LEGACY_SIGNALS);
const NATIVE_SIGNAL_SET = new Set(NATIVE_SIGNALS);
const SIGNAL_PATTERN = /^[A-Za-z][A-Za-z0-9_-]*$/;
const COLOR_PATTERN = /^#(?:[\da-fA-F]{6}|[\da-fA-F]{8})$/;
const COLOR_CACHE = new Map();
const FIELD_SETS = new WeakMap();
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

function allowedFields(allowed) {
  let set = FIELD_SETS.get(allowed);
  if (set === undefined) {
    set = new Set(allowed);
    FIELD_SETS.set(allowed, set);
  }
  return set;
}

function fields(value, allowed, label) {
  record(value, label);
  const allowedSet = allowedFields(allowed);
  for (const key in value) {
    if (own(value, key) && !allowedSet.has(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}

function record(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  return value;
}

/**
 * Validates a retained state key. The native input names are available for motion
 * and paint declarations but cannot be authored as custom target values.
 * @throws {TypeError} If the key is reserved, ambiguous or outside the signal grammar.
 */
function signalName(name, customOnly) {
  if (!SIGNAL_PATTERN.test(name) || own(Object.prototype, name) ||
      name === 'prototype' || LEGACY_SIGNAL_SET.has(name) ||
      (customOnly && NATIVE_SIGNAL_SET.has(name))) {
    throw new TypeError(`Invalid interaction signal: ${name}`);
  }
  return name;
}

function bounded(value, min, max, label) {
  if (typeof value !== 'number' || !Number.isFinite(value) || value < min || value > max) {
    throw new TypeError(`${label} must be a finite number in [${min}, ${max}].`);
  }
  return value;
}

function color(value, label) {
  if (typeof value === 'string') {
    const cached = COLOR_CACHE.get(value);
    if (cached !== undefined) return cached;
    if (COLOR_PATTERN.test(value)) {
      const normalized = (value.length === 7 ? '#FF' + value.slice(1) : value).toUpperCase();
      if (COLOR_CACHE.size < 2048) COLOR_CACHE.set(value, normalized);
      return normalized;
    }
  }
  throw new TypeError(`${label} must be a resolved #RRGGBB or #AARRGGBB color.`);
}

/**
 * Compiles the own enumerable signal entries using the supplied value decoder.
 * @returns {object|undefined} Frozen map, or undefined when no map was declared.
 */
function signalMap(raw, customOnly, read, label) {
  if (raw === undefined) return undefined;
  const source = record(raw, label);
  const out = {};
  for (const key in source) {
    if (own(source, key)) out[signalName(key, customOnly)] = read(source[key], key);
  }
  return Object.freeze(out);
}

/** Decodes a boolean or normalized target fraction; disabled must be boolean. */
function stateValue(value, key) {
  if (typeof value === 'boolean') return value;
  if (key === 'disabled') throw new TypeError('disabled must be boolean.');
  return bounded(value, 0, 1, `State ${key}`);
}

/**
 * Normalizes the retained interaction transition shared by theme tokens and state declarations.
 * @internal
 * @param {number|object} value Integral milliseconds or a plain data record containing
 * durationMs and optional easing. All integers from zero through 2^24 are representable as native floats.
 * @param {string} key Signal or token name used for validation diagnostics.
 * @returns {object} New frozen duration/easing pair; omitted easing selects ease-out-cubic.
 * Zero duration is normalized to positive zero. No animation is scheduled by this operation.
 * @throws {TypeError} For missing, nonfinite, fractional or out-of-range durations,
 * unsupported easing, unexpected fields, accessors or hidden properties.
 */
export function normalizeInteractionMotion(value, key) {
  let rawDuration = value, authoredEasing;
  if (typeof value !== 'number') {
    record(value, 'motion');
    for (const field of Reflect.ownKeys(value)) {
      const descriptor = Object.getOwnPropertyDescriptor(value, field);
      if ((field !== 'durationMs' && field !== 'easing') || !descriptor?.enumerable || !own(descriptor, 'value')) {
        throw new TypeError(`Invalid motion ${key} field: ${String(field)}`);
      }
    }
    // Use ordinary reads after descriptor admission so tracked host props retain their dependencies.
    rawDuration = own(value, 'durationMs') ? value.durationMs : undefined;
    authoredEasing = own(value, 'easing') ? value.easing : undefined;
  }
  const durationMs = bounded(rawDuration, 0, MAX_DURATION, `Motion ${key} durationMs`);
  if (!Number.isInteger(durationMs)) throw new TypeError('Motion durationMs must be integral.');
  const easing = authoredEasing === undefined ? DEFAULT_EASING : authoredEasing;
  if (!EASINGS.has(easing)) throw new TypeError(`Unknown motion easing: ${String(easing)}`);
  return Object.freeze({ durationMs: durationMs === 0 ? 0 : durationMs, easing });
}

/**
 * Builds a frozen zero-duration policy covering native input, declared custom values,
 * normal motion entries and explicitly requested custom signals. Unknown future
 * custom values are not automatically covered; application checks that obligation.
 */
function markInstant(instant, map) {
  for (const key in map) {
    if (own(map, key)) instant[key] = ZERO_MOTION;
  }
}

function instantMotions(stateMotions, stateValues, signals) {
  const instant = {};
  for (let i = 0; i < NATIVE_SIGNALS.length; i++) instant[NATIVE_SIGNALS[i]] = ZERO_MOTION;
  if (stateValues) markInstant(instant, stateValues);
  if (stateMotions) markInstant(instant, stateMotions);
  if (signals !== undefined) {
    if (!Array.isArray(signals)) throw new TypeError('Motion profile signals must be an array.');
    for (const key of signals) {
      if (typeof key !== 'string') throw new TypeError('Motion profile signal must be a string.');
      instant[signalName(key, true)] = ZERO_MOTION;
    }
  }
  return Object.freeze(instant);
}

/**
 * Compiles a self-owned target-value and motion declaration into a node modifier.
 * @param {object} definition Custom values, per-signal transitions and optional reduced-motion flag.
 * @returns {function} Reusable modifier; applies declarations to normalized node props without changing actions or identity.
 * @throws {TypeError} For invalid declarations, conflicting source/values/motions, disabled
 * disagreement or incomplete reduced-motion coverage when the modifier is applied.
 */
function source(definition) {
  const { values, motions, reducedMotion = false } = fields(definition, SOURCE_FIELDS, 'interaction source');
  if (typeof reducedMotion !== 'boolean') throw new TypeError('reducedMotion must be boolean.');
  const stateValues = signalMap(values, true, stateValue, 'state values');
  const stateMotions = signalMap(motions, false, normalizeInteractionMotion, 'state motions');
  return sourceModifier(stateValues, reducedMotion ? instantMotions(stateMotions, stateValues) : stateMotions,
    reducedMotion);
}

/**
 * Compiles normal and reduced-motion modifiers without declaring new target values.
 * @param {object} definition Optional signal transitions and custom names requiring instant motion.
 * @returns {function} Selector taking a boolean (default false); each policy reuses its modifier.
 * @throws {TypeError} For invalid declaration/selection or conflicts and uncovered custom
 * signals at application. The selected modifier must be applied to an unmodified source node.
 */
function motionProfile(definition) {
  const { motions, signals } = fields(definition, MOTION_PROFILE_FIELDS, 'motion profile');
  const stateMotions = signalMap(motions, false, normalizeInteractionMotion, 'state motions');
  const normal = sourceModifier(undefined, stateMotions);
  const reduced = sourceModifier(undefined, instantMotions(stateMotions, undefined, signals), true);
  return (reducedMotion = false) => {
    if (typeof reducedMotion !== 'boolean') throw new TypeError('reducedMotion must be boolean.');
    return reducedMotion ? reduced : normal;
  };
}

/**
 * Captures admitted map identities and validates ownership at application, not compilation.
 * Applying the same declaration again returns the input node; equivalent but independently
 * compiled declarations cannot replace existing maps. A failed check leaves the input unchanged.
 */
function sourceModifier(stateValues, stateMotions, checkCoverage = false) {
  return node => {
    const props = node.props;
    if (props.stateSource !== undefined && props.stateSource !== 'self') {
      throw new TypeError('An interaction source must read its own state.');
    }
    const existingValues = checkCoverage || stateValues !== undefined ? props.stateValues : undefined;
    if (checkCoverage && existingValues !== undefined) {
      for (const key in record(existingValues, 'state values')) {
        if (own(existingValues, key) && !own(stateMotions, key)) {
          throw new TypeError(`Reduced motion profile is missing signal ${key}.`);
        }
      }
    }
    if ((stateValues !== undefined && existingValues !== undefined && existingValues !== stateValues) ||
        (stateMotions !== undefined && props.stateMotions !== undefined && props.stateMotions !== stateMotions)) {
      throw new TypeError('An interaction source cannot replace an existing state declaration.');
    }
    if (stateValues && own(stateValues, 'disabled') && props.disabled !== undefined && props.disabled !== stateValues.disabled) {
      throw new TypeError('Conflicting disabled declarations.');
    }
    if ((stateValues === undefined || existingValues === stateValues) &&
        (stateMotions === undefined || props.stateMotions === stateMotions)) return node;
    const next = { ...props };
    if (stateValues !== undefined) next.stateValues = stateValues;
    if (stateMotions !== undefined) next.stateMotions = stateMotions;
    return { ...node, props: next };
  };
}

/**
 * Compiles one retained color reaction. Mix and alpha bases are fractions in [0,1];
 * signal coefficients are in [-1,1]. Mix terms require a second color. Values are
 * resolved colors, not theme references; interpolation remains native.
 * @returns {object} Frozen descriptor including frozen term maps when supplied.
 */
function signalCoefficient(value, key) {
  return bounded(value, -1, 1, `Signal coefficient ${key}`);
}

function compileColor(definition) {
  const { base, mix, mixBase, mixTerms, alphaBase, alphaTerms } = fields(definition, COLOR_FIELDS, 'reactive color');
  const result = { base: color(base, 'base') };
  if (mix === undefined && (mixBase !== undefined || mixTerms !== undefined)) {
    throw new TypeError('Mix terms require a mix color.');
  }
  if (mix !== undefined) result.mix = color(mix, 'mix');
  if (mixBase !== undefined) result.mixBase = bounded(mixBase, 0, 1, 'mixBase');
  if (alphaBase !== undefined) result.alphaBase = bounded(alphaBase, 0, 1, 'alphaBase');
  if (mixTerms !== undefined) result.mixTerms = signalMap(mixTerms, false, signalCoefficient, 'mix terms');
  if (alphaTerms !== undefined) result.alphaTerms = signalMap(alphaTerms, false, signalCoefficient, 'alpha terms');
  return Object.freeze(result);
}

/**
 * Compiles reactive color targets using self or direct-parent native state.
 * @param {object} definition Color targets and optional state source (default self).
 * @returns {function} Reusable modifier preserving the original node when all declarations are already attached.
 * @throws {TypeError} For empty or incompatible targets, invalid color terms, incompatible
 * node types or a conflicting source/reaction on application.
 * Shape fill/stroke and text color/glow require separate native node types; a
 * parent-sourced visual cannot also declare its own state values or motions.
 */
function visual(definition) {
  fields(definition, VISUAL_FIELDS, 'interaction visual');
  const authoredOwner = own(definition, 'source') ? definition.source : undefined;
  const owner = authoredOwner === undefined ? 'self' : authoredOwner;
  if (owner !== 'self' && owner !== 'parent') throw new TypeError('Interaction visual source must be self or parent.');
  const compiled = {};
  const keys = [];
  let shape = false, text = false;
  for (let i = 0; i < TARGETS.length; i++) {
    const target = TARGETS[i];
    const value = own(definition, target) ? definition[target] : undefined;
    if (value === undefined) continue;
    const key = target + 'Reactive';
    compiled[key] = compileColor(value);
    keys.push(key);
    if (target === 'fill' || target === 'stroke') shape = true;
    if (target === 'color' || target === 'textGlowColor') text = true;
  }
  if (!keys.length) throw new TypeError('Interaction visual requires a color target.');
  if (shape && text) throw new TypeError('Shape and text targets require separate nodes.');
  return node => {
    if ((shape && node.type !== 'shape') || (text && node.type !== 'text')) {
      throw new TypeError('Interaction visual target is unsupported on this node type.');
    }
    const props = node.props;
    if ((props.stateSource !== undefined && props.stateSource !== owner) ||
        (owner === 'parent' && (props.stateValues !== undefined || props.stateMotions !== undefined))) {
      throw new TypeError('Conflicting interaction state source.');
    }
    let changed = props.stateSource !== owner;
    for (let i = 0; i < keys.length; i++) {
      const key = keys[i];
      if (props[key] !== undefined && props[key] !== compiled[key]) {
        throw new TypeError(`Interaction visual cannot replace ${key}.`);
      }
      if (props[key] !== compiled[key]) changed = true;
    }
    if (!changed) return node;
    return { ...node, props: { ...props, stateSource: owner, ...compiled } };
  };
}

/**
 * Retained interaction authoring. Modifiers attach value, timing and color declarations;
 * native input/state interpolation owns current values, clocks and rendering. These
 * declarations do not register actions, subscribe to state or acquire a mounted owner.
 */
export const interaction = Object.freeze({ source, visual, motionProfile });
