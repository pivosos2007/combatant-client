/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { actions } from './actions.js';

const MIN_LONG = -(1n << 63n), MAX_LONG = (1n << 63n) - 1n;
function long(value) {
  return typeof value === 'number' ? Number.isSafeInteger(value)
    : typeof value === 'bigint' && value >= MIN_LONG && value <= MAX_LONG;
}
const scalars = Object.freeze({
  boolean: value => typeof value === 'boolean',
  string: value => typeof value === 'string',
  int: value => Number.isInteger(value) && value >= -2147483648 && value <= 2147483647,
  long,
  float: value => typeof value === 'number' && Number.isFinite(value) && Math.fround(value) === value,
  double: value => typeof value === 'number' && Number.isFinite(value),
});

/** Validates the selected native binding snapshot without copying or enumerating its fields. */
function read(kind, view) {
  if (typeof kind !== 'string' || !Object.hasOwn(scalars, kind)) throw new TypeError('Unknown setting scalar kind.');
  if (view === null || view?.available === false) return null;
  if (typeof view !== 'object' || Array.isArray(view)) throw new TypeError('Missing or invalid setting view.');
  const { revision, committed, display, editing, writable } = view;
  const valid = scalars[kind];
  if (!long(revision) || revision < 0 || !valid(committed) || !valid(display) ||
      typeof editing !== 'boolean' || typeof writable !== 'boolean' ||
      (editing && !writable) || (!editing && !Object.is(committed, display))) {
    throw new TypeError('Invalid native setting view for ' + kind + '.');
  }
  return view;
}

/**
 * Controlled button props for UiScriptSettingViews.openBooleanToggle. The native handler
 * receives only the canonical decimal model revision; the new value is determined on the owner.
 * Null means omit the control. No draft or setter is retained in the script.
 */
function toggle(view, name, hops = 0) {
  const current = read('boolean', view);
  if (current === null) return null;
  return { selected: current.display, disabled: !current.writable || current.editing,
    onClick: actions.mounted(name, { hops, argument: String(current.revision) }) };
}

/** Controlled props for the shared stepper and UiScriptSettingViews.openNumericStepper. */
function stepper(kind, view, incrementName, decrementName, hops = 0) {
  if (kind !== 'int' && kind !== 'float' && kind !== 'double') {
    throw new TypeError('Stepper requires an int, float or double binding.');
  }
  const current = read(kind, view);
  if (current === null) return null;
  const { canIncrement, canDecrement, editing, writable, revision, display } = current;
  if (typeof canIncrement !== 'boolean' || typeof canDecrement !== 'boolean' ||
      ((editing || !writable) && (canIncrement || canDecrement))) {
    throw new TypeError('Invalid native step availability.');
  }
  if (incrementName === decrementName) throw new TypeError('Distinct mounted step action names required.');
  const argument = String(revision);
  return { value: display, disabled: editing, readOnly: !writable, canIncrement, canDecrement,
    onIncrement: actions.mounted(incrementName, { hops, argument }),
    onDecrement: actions.mounted(decrementName, { hops, argument }) };
}

/** Read-only presentation decision for a single option. Missing or unknown projections fail closed.
 * These stable codes may be translated by the kit/application; they grant no native write access. */
export function optionAccess(state, key) {
  if (!record(state) || state.available !== true || typeof key !== 'string' ||
      typeof state.writable !== 'boolean') return 'UNAVAILABLE';
  const access = state.optionAccess;
  if (!record(access) || !Object.hasOwn(access, key)) return 'UNAVAILABLE';
  const status = access[key];
  switch (status) {
    case 'WRITABLE': return state.writable === true ? status : 'GROUP_READ_ONLY';
    case 'MODEL_READ_ONLY': case 'HOST_READ_ONLY': case 'GROUP_READ_ONLY': return status;
    default: return 'UNAVAILABLE';
  }
}

/** Controlled kit props from a catalog snapshot; no stale revision is encoded into actions. */
function catalogToggle(view, action) {
  const current = read('boolean', view);
  if (current === null) return null;
  if (typeof action !== 'string' || !action) throw new TypeError('Missing catalog activation.');
  return { selected: current.display, disabled: !current.writable || current.editing, onClick: action };
}

function groupOption(state, key, action) {
  const access = optionAccess(state, key);
  if (access === 'UNAVAILABLE') return null;
  const {editing, writable, display} = state;
  if (typeof editing !== 'boolean' || (editing && !writable) || !record(display) ||
      !Object.hasOwn(display, key) || typeof display[key] !== 'boolean') return null;
  if (typeof action !== 'string' || !action) throw new TypeError('Missing catalog activation.');
  return { selected: display[key], disabled: editing || access !== 'WRITABLE', onClick: action, access };
}

function record(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function boundedArray(value, min = 0, max = 256) {
  return Array.isArray(value) && value.length >= min && value.length <= max;
}

function nonnegativeLong(value) {
  return long(value) && value >= 0;
}

function semanticColor(value) {
  return record(value) && scalars.int(value.argb) && scalars.boolean(value.rainbow);
}

// This is a shallow native read-side contract, not the command proposal validator.
// Never enumerate rows or subscribe to all their fields merely to display a viewport.
const compositeViews = Object.freeze({
  color: value => semanticColor(value) && scalars.boolean(value.supportsAlpha),
  'string-list': value => boundedArray(value),
  'color-list': value => record(value) && boundedArray(value.entries) && semanticColor(value.fallback) &&
    scalars.boolean(value.supportsAlpha) && nonnegativeLong(value.listRevision) && nonnegativeLong(value.fallbackRevision),
  'cooldown-rules': value => boundedArray(value),
  gradient: value => record(value) && scalars.boolean(value.enabled) &&
    typeof value.angleDegrees === 'number' && value.angleDegrees >= 0 && value.angleDegrees <= 360 &&
    Number.isInteger(value.maxStops) && value.maxStops >= 2 && value.maxStops <= 256 &&
    scalars.boolean(value.supportsAlpha) && scalars.boolean(value.supportsRainbow) &&
    boundedArray(value.stops, 2, value.maxStops),
});

// Presentation validation is intentionally independent of command correlation. Native
// snapshots are authoritative; reading sequence or receipt data here only broadens dependencies.
function readCompositeShape(kind, view, includeCommitted) {
  if (typeof kind !== 'string' || !Object.hasOwn(compositeViews, kind)) throw new TypeError('Unknown composite setting kind.');
  if (view === null || view?.available === false) return null;
  if (!record(view) || view.available !== true) throw new TypeError('Missing or invalid composite setting view.');
  const {editing, writable, display} = view;
  const valid = compositeViews[kind];
  if (typeof editing !== 'boolean' || typeof writable !== 'boolean' || (editing && !writable) || !valid(display)) {
    throw new TypeError('Invalid native composite setting presentation for ' + kind + '.');
  }
  if (includeCommitted) {
    const committed = view.committed;
    if (committed !== display && !valid(committed)) {
      throw new TypeError('Invalid native composite setting presentation for ' + kind + '.');
    }
  }
  return view;
}

/** @internal Read the presentation facet only. No command metadata is sampled. */
export function readCompositePresentation(kind, view) {
  return readCompositeShape(kind, view, true);
}

/** Read a host-declared composite catalog slot without copying its payload or walking its rows.
 * The kind comes from the declaration, not from inference over the untagged snapshot.
 * Receipt fields are deliberately not sampled. Complete proposal validation stays in settingControl. */
function readComposite(kind, view) {
  const current = readCompositePresentation(kind, view);
  if (current === null) return null;
  const {bindingId, revision, acceptedThrough, editId, editing} = current;
  if (!long(bindingId) || bindingId <= 0 || !nonnegativeLong(revision) ||
      !nonnegativeLong(acceptedThrough) || !nonnegativeLong(editId) || editId > acceptedThrough ||
      (editing ? editId <= 0 : editId !== 0 && editId !== 0n)) {
    throw new TypeError('Invalid native composite setting view for ' + kind + '.');
  }
  return current;
}

/** Presentation props for a single color channel editing the stored semantic fallback.
 * Rainbow is independent of ARGB; never sample an animated color and write it into the setting.
 * The supplied action is owned by the native catalog. No multi-channel capture policy is invented here. */
function catalogColorChannel(view, channel, hueHint, action) {
  const current = readCompositeShape('color', view, false);
  if (current === null) return null;
  if ((channel !== 'hue' && channel !== 'alpha' && channel !== 'area') ||
      !Number.isFinite(hueHint) || typeof action !== 'string' || !action.trim()) {
    throw new TypeError('Invalid catalog color channel presentation.');
  }
  const {argb, rainbow, supportsAlpha} = current.display;
  const readOnly = !current.writable;
  return {value: argb, rainbow, supportsAlpha, channel, hueHint, editing: current.editing, readOnly,
    disabled: readOnly || (channel === 'alpha' && !supportsAlpha), onClick: action};
}

function collectionId(kind, item) {
  const id = kind === 'string-list' ? item : record(item) && Object.hasOwn(item, 'id') ? item.id : null;
  return typeof id === 'string' && id.length > 0 && id.length <= 256 ? id : null;
}

const COLLECTION_INTENT_KINDS = new Set(['string-list', 'color-list', 'cooldown-rules']);
const COLLECTION_INTENT_OPERATIONS = ['remove', 'earlier', 'later'];
const COLLECTION_INTENT_CONTROL = /[\u0000-\u001f\u007f-\u009f]/u;

// The terminal marker preserves IDs ending in spaces across native action parsing.
// IDs containing native-forbidden controls cannot use this intent representation.
function collectionIntent(kind, operation, id) {
  if (!COLLECTION_INTENT_KINDS.has(kind) || !COLLECTION_INTENT_OPERATIONS.includes(operation) ||
      typeof id !== 'string' || id.length === 0 || id.length > 256 || COLLECTION_INTENT_CONTROL.test(id)) return null;
  return `collection:${kind}:${operation}:${id}!`;
}

/** Resolve only the declared collection kind and supported discrete operations.
 * This is a presentation intent, not an authorization or an array index. */
function collectionIntentOperation(kind, intent) {
  if (!COLLECTION_INTENT_KINDS.has(kind) || typeof intent !== 'string' || !intent.endsWith('!')) return null;
  const prefix = `collection:${kind}:`;
  if (!intent.startsWith(prefix)) return null;
  const separator = intent.indexOf(':', prefix.length);
  if (separator < 0) return null;
  const operation = intent.slice(prefix.length, separator), id = intent.slice(separator + 1, -1);
  if (collectionIntent(kind, operation, id) !== intent) return null;
  return operation === 'remove' ? {type: 'remove', id} : {type: 'step', id, direction: operation};
}

/** Project a single row into direct CLICK-shell member descriptors. Availability must
 * come from the full source, never the first/last item of a virtual window. This does
 * not inspect the collection, retain an index or grant model write permission. */
function collectionRowActions(kind, row, policy) {
  if (!COLLECTION_INTENT_KINDS.has(kind) || !record(policy) ||
      typeof policy.canRemove !== 'boolean' || typeof policy.canMoveEarlier !== 'boolean' ||
      typeof policy.canMoveLater !== 'boolean') throw new TypeError('Invalid collection row action policy.');
  const id = collectionId(kind, row);
  if (id === null || COLLECTION_INTENT_CONTROL.test(id)) return [];
  return COLLECTION_INTENT_OPERATIONS.map((operation, i) => {
    const intent = collectionIntent(kind, operation, id);
    const allowed = i === 0 ? policy.canRemove : i === 1 ? policy.canMoveEarlier : policy.canMoveLater;
    return {key: intent, intent, disabled: !allowed};
  });
}

/** Build one complete ordered replacement from a full native payload (not a projected window).
 * Use the current settingEdit callback's committed value for atomic Apply. IDs, not indices,
 * select rows; null beforeId appends. A missing target, collision, boundary or no-op returns null.
 * Retained entries are borrowed read-only values. applyComposite owns detached wire lowering,
 * complete value validation and correlation; native policy still owns authorization. */
function collectionProposal(kind, snapshot, operation) {
  if (kind !== 'string-list' && kind !== 'color-list' && kind !== 'cooldown-rules') return null;
  if (!compositeViews[kind](snapshot) || !record(operation)) return null;
  const rows = kind === 'color-list' ? snapshot.entries : snapshot;
  const positions = new Map();
  for (let i = 0; i < rows.length; i++) {
    if (!Object.hasOwn(rows, i)) return null;
    const id = collectionId(kind, rows[i]);
    if (id === null || positions.has(id)) return null;
    positions.set(id, i);
  }
  const {type, id, item, beforeId, direction} = operation;
  const from = positions.get(id);
  switch (type) {
    case 'insert': {
      const key = collectionId(kind, item);
      const to = beforeId === null ? rows.length : positions.get(beforeId);
      if (rows.length === 256 || key === null || positions.has(key) || to === undefined) return null;
      const result = rows.slice();
      result.splice(to, 0, item);
      return result;
    }
    case 'remove': {
      if (from === undefined) return null;
      const result = rows.slice();
      result.splice(from, 1);
      return result;
    }
    case 'replace': {
      const key = collectionId(kind, item);
      // A record edit preserves the row identity. In a string-list the value is its ID,
      // so an explicit replacement may rename it if the new ID is not already present.
      if (from === undefined || key === null || (kind !== 'string-list' && key !== id) ||
          (key !== id && positions.has(key)) || Object.is(rows[from], item)) return null;
      const result = rows.slice();
      result[from] = item;
      return result;
    }
    case 'move': {
      const anchor = beforeId === null ? rows.length : positions.get(beforeId);
      if (from === undefined || anchor === undefined || anchor === from || anchor === from + 1) return null;
      const result = rows.slice();
      result.splice(from, 1);
      result.splice(anchor > from ? anchor - 1 : anchor, 0, rows[from]);
      return result;
    }
    case 'step': {
      if (from === undefined || (direction !== 'earlier' && direction !== 'later')) return null;
      const to = from + (direction === 'earlier' ? -1 : 1);
      if (to < 0 || to >= rows.length) return null;
      const result = rows.slice();
      result[from] = rows[to];
      result[to] = rows[from];
      return result;
    }
    default: return null;
  }
}

function gradientStopId(id) {
  return typeof id === 'string' && id.length > 0 && id.length <= 64;
}

function gradientPosition(value) {
  return typeof value === 'number' && value >= 0 && value <= 1;
}

function gradientColor(value, snapshot) {
  return semanticColor(value) && (snapshot.supportsAlpha || (value.argb >>> 24) === 255) &&
    (snapshot.supportsRainbow || !value.rainbow);
}

// Equal-position stops are ordered hard edges. An explicit anchor must belong to
// the same position; otherwise the new stop follows that position's existing run.
function insertGradientStop(rows, stop, beforeId) {
  let index = 0;
  if (beforeId !== undefined && beforeId !== null) {
    index = rows.findIndex(row => row.id === beforeId);
    if (index < 0 || rows[index].position !== stop.position) return false;
  } else {
    while (index < rows.length && rows[index].position <= stop.position) index++;
  }
  rows.splice(index, 0, stop);
  return true;
}

/** One complete gradient proposal from a full native snapshot. No local edit state.
 * Position and angle use native float precision; unchanged stop identities and hard-edge
 * order are retained. Unlike collectionProposal, a valid no-op returns a proposal so a
 * drag may preview its original value again. Null denotes an invalid intent only.
 * Model permissions, full wire validation and edit correlation stay in the command path. */
function gradientProposal(snapshot, operation) {
  if (!compositeViews.gradient(snapshot) || !record(operation)) return null;
  const source = snapshot.stops;
  const positions = new Map();
  let last = -1;
  for (let i = 0; i < source.length; i++) {
    if (!Object.hasOwn(source, i)) return null;
    const stop = source[i];
    if (!record(stop) || !gradientStopId(stop.id) || positions.has(stop.id) ||
        !gradientPosition(stop.position) || stop.position < last || !gradientColor(stop, snapshot)) return null;
    positions.set(stop.id, i);
    last = stop.position;
  }
  if (source[0].position !== 0 || last !== 1) return null;
  let enabled = snapshot.enabled, angleDegrees = snapshot.angleDegrees, stops = source;
  const {type, id, beforeId} = operation;
  const from = positions.get(id);
  switch (type) {
    case 'set-enabled':
      if (typeof operation.enabled !== 'boolean') return null;
      enabled = operation.enabled;
      break;
    case 'set-angle': {
      const angle = operation.angleDegrees;
      if (typeof angle !== 'number' || !(angle >= 0 && angle <= 360)) return null;
      angleDegrees = Math.fround(angle);
      break;
    }
    case 'insert': {
      const stop = operation.stop;
      if (source.length >= snapshot.maxStops || !record(stop) || !gradientStopId(stop.id) ||
          positions.has(stop.id) || !gradientPosition(stop.position) || !gradientColor(stop, snapshot)) return null;
      stops = source.slice();
      if (!insertGradientStop(stops, {id: stop.id, position: Math.fround(stop.position),
        argb: stop.argb, rainbow: stop.rainbow}, beforeId)) return null;
      break;
    }
    case 'remove':
      if (from === undefined || source.length <= 2) return null;
      stops = source.slice();
      stops.splice(from, 1);
      break;
    case 'move': {
      if (from === undefined || !gradientPosition(operation.position)) return null;
      const old = source[from], position = Math.fround(operation.position);
      // Do not reorder a hard edge merely because a pointer samples the same float position.
      if (position === old.position && beforeId === undefined) break;
      if (beforeId === id) return null;
      stops = source.slice();
      stops.splice(from, 1);
      if (!insertGradientStop(stops, {id: old.id, position, argb: old.argb, rainbow: old.rainbow}, beforeId)) return null;
      break;
    }
    case 'recolor': {
      const color = operation.color;
      if (from === undefined || !gradientColor(color, snapshot)) return null;
      const old = source[from];
      if (old.argb === color.argb && old.rainbow === color.rainbow) break;
      stops = source.slice();
      stops[from] = {id: old.id, position: old.position, argb: color.argb, rainbow: color.rainbow};
      break;
    }
    default: return null;
  }
  // Coverage is the native invariant, not a privileged endpoint ID. Duplicate endpoint
  // positions may permit removing/moving one stop without losing coverage.
  if (stops[0].position !== 0 || stops[stops.length - 1].position !== 1) return null;
  return {enabled, angleDegrees, stops};
}

export const settings = Object.freeze({ read, toggle, stepper, catalogToggle, groupOption, readComposite,
  catalogColorChannel, collectionProposal, collectionRowActions, collectionIntentOperation, gradientProposal });
