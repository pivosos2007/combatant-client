/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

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
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

function fields(value, allowed, label) {
  record(value, label);
  for (const key of Object.keys(value)) {
    if (!allowed.includes(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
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

function signalName(name, customOnly) {
  if (!/^[A-Za-z][A-Za-z0-9_-]*$/.test(name) || own(Object.prototype, name) ||
      name === 'prototype' || LEGACY_SIGNALS.includes(name) ||
      (customOnly && NATIVE_SIGNALS.includes(name))) {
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
  if (typeof value === 'string' && /^#(?:[\da-fA-F]{6}|[\da-fA-F]{8})$/.test(value)) {
    return (value.length === 7 ? '#FF' + value.slice(1) : value).toUpperCase();
  }
  throw new TypeError(`${label} must be a resolved #RRGGBB or #AARRGGBB color.`);
}

function signalMap(raw, customOnly, read, label) {
  if (raw === undefined) return undefined;
  const out = {};
  for (const key of Object.keys(record(raw, label))) {
    out[signalName(key, customOnly)] = read(raw[key], key);
  }
  return Object.freeze(out);
}

function stateValue(value, key) {
  if (typeof value === 'boolean') return value;
  if (key === 'disabled') throw new TypeError('disabled must be boolean.');
  return bounded(value, 0, 1, `State ${key}`);
}

function motionSpec(value, key) {
  const spec = typeof value === 'number' ? { durationMs: value } : fields(value, ['durationMs', 'easing'], 'motion');
  const durationMs = bounded(spec.durationMs, 0, MAX_DURATION, `Motion ${key} durationMs`);
  if (!Number.isInteger(durationMs)) throw new TypeError('Motion durationMs must be integral.');
  const authoredEasing = spec.easing;
  const easing = authoredEasing === undefined ? DEFAULT_EASING : authoredEasing;
  if (!EASINGS.has(easing)) throw new TypeError(`Unknown motion easing: ${String(easing)}`);
  return Object.freeze({ durationMs, easing });
}

function instantMotions(stateMotions, stateValues, signals) {
  const instant = {};
  for (const key of NATIVE_SIGNALS) instant[key] = ZERO_MOTION;
  if (stateValues) for (const key of Object.keys(stateValues)) instant[key] = ZERO_MOTION;
  if (stateMotions) for (const key of Object.keys(stateMotions)) instant[key] = ZERO_MOTION;
  if (signals !== undefined) {
    if (!Array.isArray(signals)) throw new TypeError('Motion profile signals must be an array.');
    for (const key of signals) {
      if (typeof key !== 'string') throw new TypeError('Motion profile signal must be a string.');
      instant[signalName(key, true)] = ZERO_MOTION;
    }
  }
  return Object.freeze(instant);
}

function source(definition) {
  const { values, motions, reducedMotion = false } = fields(definition, SOURCE_FIELDS, 'interaction source');
  if (typeof reducedMotion !== 'boolean') throw new TypeError('reducedMotion must be boolean.');
  const stateValues = signalMap(values, true, stateValue, 'state values');
  const stateMotions = signalMap(motions, false, motionSpec, 'state motions');
  return sourceModifier(stateValues, reducedMotion ? instantMotions(stateMotions, stateValues) : stateMotions,
    reducedMotion);
}

function motionProfile(definition) {
  const { motions, signals } = fields(definition, MOTION_PROFILE_FIELDS, 'motion profile');
  const stateMotions = signalMap(motions, false, motionSpec, 'state motions');
  const normal = sourceModifier(undefined, stateMotions);
  const reduced = sourceModifier(undefined, instantMotions(stateMotions, undefined, signals), true);
  return (reducedMotion = false) => {
    if (typeof reducedMotion !== 'boolean') throw new TypeError('reducedMotion must be boolean.');
    return reducedMotion ? reduced : normal;
  };
}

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

function compileColor(definition) {
  const { base, mix, mixBase, mixTerms, alphaBase, alphaTerms } = fields(definition, COLOR_FIELDS, 'reactive color');
  const result = { base: color(base, 'base') };
  if (mix === undefined && (mixBase !== undefined || mixTerms !== undefined)) {
    throw new TypeError('Mix terms require a mix color.');
  }
  if (mix !== undefined) result.mix = color(mix, 'mix');
  if (mixBase !== undefined) result.mixBase = bounded(mixBase, 0, 1, 'mixBase');
  if (alphaBase !== undefined) result.alphaBase = bounded(alphaBase, 0, 1, 'alphaBase');
  const terms = (value, key) => bounded(value, -1, 1, `Signal coefficient ${key}`);
  if (mixTerms !== undefined) result.mixTerms = signalMap(mixTerms, false, terms, 'mix terms');
  if (alphaTerms !== undefined) result.alphaTerms = signalMap(alphaTerms, false, terms, 'alpha terms');
  return Object.freeze(result);
}

function visual(definition) {
  fields(definition, ['source', ...TARGETS], 'interaction visual');
  const authoredOwner = own(definition, 'source') ? definition.source : undefined;
  const owner = authoredOwner === undefined ? 'self' : authoredOwner;
  if (owner !== 'self' && owner !== 'parent') throw new TypeError('Interaction visual source must be self or parent.');
  const compiled = {};
  let shape = false, text = false;
  for (const target of TARGETS) {
    const value = own(definition, target) ? definition[target] : undefined;
    if (value === undefined) continue;
    compiled[target + 'Reactive'] = compileColor(value);
    if (target === 'fill' || target === 'stroke') shape = true;
    if (target === 'color' || target === 'textGlowColor') text = true;
  }
  const keys = Object.keys(compiled);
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
    for (const key of keys) {
      if (props[key] !== undefined && props[key] !== compiled[key]) {
        throw new TypeError(`Interaction visual cannot replace ${key}.`);
      }
      if (props[key] !== compiled[key]) changed = true;
    }
    if (!changed) return node;
    return { ...node, props: { ...props, stateSource: owner, ...compiled } };
  };
}

/** Retained color/motion authoring; modifiers preserve node identity and action references. */
export const interaction = Object.freeze({ source, visual, motionProfile });
