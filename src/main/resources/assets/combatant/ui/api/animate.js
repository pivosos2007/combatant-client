/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/*
 * Shared declarative animation authoring for every UI kit.
 * Tracks are serialized into node.props.animation; the native UI runtime owns
 * clocks, easing/spring sampling and property publication. Kits never create
 * per-kit timers or animation backends.
 */

const PROPERTIES = Object.freeze([
  'runtimeOpacity', 'paintTranslateX', 'paintTranslateY', 'paintScale', 'phase',
]);
const PROPERTY_SET = new Set(PROPERTIES);
const DIRECTIONS = new Set(['normal', 'reverse', 'alternate', 'alternate-reverse']);
const FILLS = new Set(['none', 'backwards', 'forwards', 'both']);
const BUILTIN_EASINGS = Object.freeze({
  linear: 'LINEAR',
  smooth: 'SMOOTHSTEP',
  smoothstep: 'SMOOTHSTEP',
  'ease-in': 'IN_CUBIC',
  'in-cubic': 'IN_CUBIC',
  'ease-in-cubic': 'IN_CUBIC',
  'ease-out': 'OUT_CUBIC',
  'out-cubic': 'OUT_CUBIC',
  'ease-out-cubic': 'OUT_CUBIC',
  'ease-in-out': 'IN_OUT_CUBIC',
  'in-out-cubic': 'IN_OUT_CUBIC',
  'ease-in-out-cubic': 'IN_OUT_CUBIC',
  'in-out': 'IN_OUT_CUBIC',
  'ease-out-back': 'OUT_BACK',
  'out-back': 'OUT_BACK',
  'ease-in-back': 'IN_BACK',
  'in-back': 'IN_BACK',
  'ease-out-sine': 'OUT_SINE',
  'out-sine': 'OUT_SINE',
  'ease-in-sine': 'IN_SINE',
  'in-sine': 'IN_SINE',
  'ease-in-out-sine': 'IN_OUT_SINE',
  'in-out-sine': 'IN_OUT_SINE',
  'ease-out-quad': 'OUT_QUAD',
  'out-quad': 'OUT_QUAD',
  'ease-in-quad': 'IN_QUAD',
  'in-quad': 'IN_QUAD',
  'ease-in-out-quad': 'IN_OUT_QUAD',
  'in-out-quad': 'IN_OUT_QUAD',
  'ease-out-quart': 'OUT_QUART',
  'out-quart': 'OUT_QUART',
  'ease-out-expo': 'OUT_EXPO',
  'out-expo': 'OUT_EXPO',
  'ease-out-circ': 'OUT_CIRC',
  'out-circ': 'OUT_CIRC',
  'ease-out-elastic': 'OUT_ELASTIC',
  'out-elastic': 'OUT_ELASTIC',
  'ease-out-bounce': 'OUT_BOUNCE',
  'out-bounce': 'OUT_BOUNCE',
});
const EASING_NAMES = new Set([
  'LINEAR', 'SMOOTHSTEP', 'SMOOTHERSTEP',
  'IN_SINE', 'OUT_SINE', 'IN_OUT_SINE', 'IN_QUAD', 'OUT_QUAD', 'IN_OUT_QUAD',
  'IN_CUBIC', 'OUT_CUBIC', 'IN_OUT_CUBIC', 'IN_QUART', 'OUT_QUART', 'IN_OUT_QUART',
  'IN_QUINT', 'OUT_QUINT', 'IN_OUT_QUINT', 'IN_EXPO', 'OUT_EXPO', 'IN_OUT_EXPO',
  'IN_CIRC', 'OUT_CIRC', 'IN_OUT_CIRC', 'IN_BACK', 'OUT_BACK', 'IN_OUT_BACK',
  'OUT_BOUNCE', 'IN_BOUNCE', 'IN_OUT_BOUNCE', 'IN_ELASTIC', 'OUT_ELASTIC', 'IN_OUT_ELASTIC',
]);

function plainRecord(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  const prototype = Object.getPrototypeOf(value);
  if (prototype !== Object.prototype && prototype !== null) {
    throw new TypeError(`${label} must be a plain object.`);
  }
  return value;
}
function ownKeys(value, allowed, label) {
  for (const key of Object.keys(value)) {
    if (!allowed.has(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}
function finite(value, label) {
  if (typeof value !== 'number' || !Number.isFinite(value)) {
    throw new TypeError(`${label} must be a finite number.`);
  }
  return value;
}
function nonNegative(value, label) {
  const number = finite(value, label);
  if (number < 0) throw new RangeError(`${label} must be >= 0.`);
  return number;
}
function positive(value, label) {
  const number = finite(value, label);
  if (number <= 0) throw new RangeError(`${label} must be > 0.`);
  return number;
}
function property(value) {
  if (typeof value !== 'string' || !PROPERTY_SET.has(value)) {
    throw new RangeError(`Unknown animated property: ${String(value)}`);
  }
  return value;
}
function easing(value) {
  if (value === undefined) return 'OUT_CUBIC';
  if (typeof value === 'string') {
    const key = value.trim().toLowerCase().replaceAll('_', '-');
    if (EASING_NAMES.has(value.trim())) return value.trim();
    if (Object.hasOwn(BUILTIN_EASINGS, key)) return BUILTIN_EASINGS[key];
    throw new RangeError(`Unknown easing: ${value}`);
  }
  if (Array.isArray(value)) {
    if (value.length !== 4) throw new RangeError('Bezier easing requires four numbers.');
    const [x1, y1, x2, y2] = value.map((item, index) => finite(item, `easing[${index}]`));
    if (x1 < 0 || x1 > 1 || x2 < 0 || x2 > 1) throw new RangeError('Bezier x controls must be in [0, 1].');
    return Object.freeze({ kind: 'bezier', x1, y1, x2, y2 });
  }
  const spec = plainRecord(value, 'easing');
  if (spec.kind !== 'bezier') throw new TypeError('Easing objects require kind: "bezier".');
  ownKeys(spec, new Set(['kind', 'x1', 'y1', 'x2', 'y2']), 'easing');
  return easing([spec.x1, spec.y1, spec.x2, spec.y2]);
}
function timing(options, label, defaultDuration) {
  ownKeys(options, new Set(['durationMs', 'delayMs', 'easing', 'iterations', 'direction', 'fill']), label);
  const durationMs = options.durationMs === undefined ? defaultDuration : nonNegative(options.durationMs, `${label}.durationMs`);
  if (durationMs === undefined) throw new TypeError(`${label}.durationMs is required.`);
  const delayMs = options.delayMs === undefined ? 0 : nonNegative(options.delayMs, `${label}.delayMs`);
  const iterations = options.iterations === undefined ? 1 : options.iterations;
  if (iterations !== 'infinite') {
    if (!Number.isInteger(iterations) || iterations < 1) {
      throw new RangeError(`${label}.iterations must be a positive integer or "infinite".`);
    }
    if (durationMs === 0 && iterations !== 1) throw new RangeError(`${label}: zero duration cannot repeat.`);
  } else if (durationMs === 0) {
    throw new RangeError(`${label}: zero duration cannot loop.`);
  }
  const direction = options.direction === undefined ? 'normal' : options.direction;
  if (!DIRECTIONS.has(direction)) throw new RangeError(`${label}.direction is invalid.`);
  const fill = options.fill === undefined ? 'both' : options.fill;
  if (!FILLS.has(fill)) throw new RangeError(`${label}.fill is invalid.`);
  return { durationMs, delayMs, easing: easing(options.easing), iterations, direction, fill };
}
function tween(propertyName, from, to, options = {}) {
  const name = property(propertyName);
  const spec = plainRecord(options, 'animate.tween options');
  const base = timing(spec, 'animate.tween', undefined);
  finite(from, 'animate.tween.from');
  finite(to, 'animate.tween.to');
  return Object.freeze({ kind: 'tween', property: name, from, to, ...base });
}
function loop(propertyName, from, to, durationMs, options = {}) {
  const spec = plainRecord(options, 'animate.loop options');
  return tween(propertyName, from, to, {
    ...spec, durationMs: positive(durationMs, 'animate.loop durationMs'),
    easing: spec.easing ?? 'LINEAR', iterations: 'infinite', fill: 'both',
  });
}
function spring(propertyName, from, to, options = {}) {
  const name = property(propertyName);
  const spec = plainRecord(options, 'animate.spring options');
  ownKeys(spec, new Set(['stiffness', 'damping', 'mass', 'delayMs', 'restDelta', 'restSpeed', 'durationMs', 'bounce']), 'animate.spring');
  finite(from, 'animate.spring.from');
  finite(to, 'animate.spring.to');
  const delayMs = spec.delayMs === undefined ? 0 : nonNegative(spec.delayMs, 'animate.spring.delayMs');
  const restDelta = spec.restDelta === undefined ? 0.001 : positive(spec.restDelta, 'animate.spring.restDelta');
  const restSpeed = spec.restSpeed === undefined ? 0.001 : positive(spec.restSpeed, 'animate.spring.restSpeed');
  let stiffness, damping, mass;
  if (spec.durationMs !== undefined || spec.bounce !== undefined) {
    if (spec.stiffness !== undefined || spec.damping !== undefined || spec.mass !== undefined) {
      throw new TypeError('animate.spring accepts either stiffness/damping/mass or durationMs/bounce.');
    }
    const durationMs = positive(spec.durationMs ?? 480, 'animate.spring.durationMs');
    const bounce = spec.bounce === undefined ? 0 : finite(spec.bounce, 'animate.spring.bounce');
    if (bounce < 0 || bounce > 1) throw new RangeError('animate.spring.bounce must be in [0, 1].');
    mass = 1;
    const dampingRatio = Math.max(0.05, 1 - bounce * 0.9);
    const seconds = durationMs / 1000;
    const omega = Math.max(1, (2 * Math.PI * 1.35) / seconds);
    stiffness = mass * omega * omega;
    damping = 2 * dampingRatio * Math.sqrt(stiffness * mass);
  } else {
    stiffness = positive(spec.stiffness ?? 100, 'animate.spring.stiffness');
    damping = positive(spec.damping ?? 10, 'animate.spring.damping');
    mass = positive(spec.mass ?? 1, 'animate.spring.mass');
  }
  return Object.freeze({
    kind: 'spring', property: name, from, to, stiffness, damping, mass, delayMs, restDelta, restSpeed,
  });
}
function keyframes(propertyName, keys, options = {}) {
  const name = property(propertyName);
  if (!Array.isArray(keys) || keys.length < 2) throw new TypeError('animate.keyframes requires at least two keys.');
  const spec = plainRecord(options, 'animate.keyframes options');
  const normalized = keys.map((key, index) => {
    const entry = plainRecord(key, `animate.keyframes[${index}]`);
    ownKeys(entry, new Set(['atMs', 'value', 'easing']), 'keyframe');
    const atMs = nonNegative(entry.atMs, `animate.keyframes[${index}].atMs`);
    const value = finite(entry.value, `animate.keyframes[${index}].value`);
    if (index === 0 && atMs !== 0) throw new RangeError('animate.keyframes must start at 0ms.');
    if (index > 0 && atMs <= finite(keys[index - 1]?.atMs, 'keyframe atMs')) {
      throw new RangeError('animate.keyframes times must increase.');
    }
    return Object.freeze({
      atMs, value,
      ...(entry.easing === undefined || index === keys.length - 1 ? {} : { easing: easing(entry.easing) }),
    });
  });
  const durationMs = normalized[normalized.length - 1].atMs;
  if (durationMs <= 0) throw new RangeError('animate.keyframes duration must be positive.');
  if (spec.durationMs !== undefined && spec.durationMs !== durationMs) {
    throw new RangeError('animate.keyframes.durationMs must match final key time.');
  }
  const { durationMs: ignored, ...rest } = spec;
  const base = timing({ ...rest, durationMs, easing: 'LINEAR' }, 'animate.keyframes', durationMs);
  return Object.freeze({ kind: 'keyframes', property: name, keys: Object.freeze(normalized), ...base });
}
function plan(spec = {}) {
  const value = plainRecord(spec, 'animate.plan');
  ownKeys(value, new Set(['mount', 'loop', 'id']), 'animate.plan');
  const validate = (tracks, label) => {
    if (tracks === undefined) return Object.freeze([]);
    if (!Array.isArray(tracks)) throw new TypeError(`animate.plan.${label} must be an array.`);
    return Object.freeze(tracks.map((track, index) => {
      if (track === null || typeof track !== 'object' || Array.isArray(track)) {
        throw new TypeError(`animate.plan.${label}[${index}] must be a track.`);
      }
      if (!Object.isFrozen(track) || !['tween', 'keyframes', 'spring'].includes(track.kind)) {
        throw new TypeError(`animate.plan.${label}[${index}] must be created by animate.tween/keyframes/spring.`);
      }
      return track;
    }));
  };
  const mount = validate(value.mount, 'mount');
  const loops = validate(value.loop, 'loop');
  if (mount.length === 0 && loops.length === 0) throw new TypeError('animate.plan requires at least one track.');
  if (mount.some(track => track.kind === 'tween' && track.iterations === 'infinite')) {
    throw new RangeError('animate.plan.mount only accepts finite tracks; use animate.plan.loop for infinite tracks.');
  }
  if (loops.some(track => track.kind !== 'tween' || track.iterations !== 'infinite')) {
    throw new RangeError('animate.plan.loop only accepts animate.loop tracks.');
  }
  if (value.id !== undefined && (typeof value.id !== 'string' || value.id.length === 0)) {
    throw new TypeError('animate.plan.id must be a non-empty string.');
  }
  return Object.freeze({
    ...(value.id === undefined ? {} : { id: value.id }),
    mount, loop: loops,
  });
}
function glyphs(text) {
  if (typeof text !== 'string') throw new TypeError('animate.glyphs requires a string.');
  return Object.freeze(Array.from(text, (char, index) => Object.freeze({ char, index })));
}

export const animate = Object.freeze({
  properties: PROPERTIES,
  tween, keyframes, spring, loop, plan, glyphs,
});
