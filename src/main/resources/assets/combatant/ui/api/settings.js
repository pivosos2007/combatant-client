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
  if (state?.available !== true || typeof key !== 'string' || state.optionAccess == null ||
      !Object.hasOwn(state.optionAccess, key)) return 'UNAVAILABLE';
  const status = state.optionAccess[key];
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
  if (access === 'UNAVAILABLE' || !state.display || !Object.hasOwn(state.display, key) ||
      typeof state.display[key] !== 'boolean') return null;
  if (typeof action !== 'string' || !action) throw new TypeError('Missing catalog activation.');
  return { selected: state.display[key], disabled: state.editing || access !== 'WRITABLE', onClick: action, access };
}

export const settings = Object.freeze({ read, toggle, stepper, catalogToggle, groupOption });
