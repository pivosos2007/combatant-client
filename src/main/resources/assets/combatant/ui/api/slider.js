/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { control } from './control.js';
import { range } from './range.js';
import { settingControl } from './setting-control.js';

function record(value, label) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError(label + ' must be a plain object.');
  }
  return value;
}

function flag(value, name) {
  if (value === undefined) return false;
  if (typeof value !== 'boolean') throw new TypeError(name + ' must be boolean.');
  return value;
}

/**
 * Defines a controlled range presentation backed by a single native BUTTON. The supplied
 * action requests activation; drag and keyboard value edits are not part of this contract.
 * The presentation receives the raw value and a clipped projection. A read-only or
 * degenerate range disables the activation owner, without removing its action reference.
 */
function define(id, definition) {
  record(definition, 'Slider definition');
  for (const key of Object.keys(definition)) {
    if (key !== 'present' && key !== 'motions') throw new TypeError('Unknown slider definition field: ' + key);
  }
  const { present, motions } = definition;
  if (typeof present !== 'function') throw new TypeError('Slider requires a presentation.');
  const Button = control.defineButton(id, 'action', {
    motions,
    present: (props, scope) => present(props, range.project(props.value, props.min, props.max), scope),
  });
  return function sliderPresentation(props) {
    record(props, 'Slider props');
    const disabled = flag(props.disabled, 'Slider disabled');
    const readOnly = flag(props.readOnly, 'Slider readOnly');
    if (props.onSecondaryClick !== undefined || props.onAuxiliaryClick !== undefined) {
      throw new TypeError('Slider owns only the primary activation.');
    }
    return Button({ ...props, readOnly, disabled: disabled || readOnly || props.min === props.max });
  };
}

function validBounds(kind, min, max) {
  if (!Number.isFinite(min) || !Number.isFinite(max) || min >= max) return false;
  if (kind === 'i32') return Number.isInteger(min) && Number.isInteger(max) &&
    min >= -2147483648 && max <= 2147483647;
  if (kind === 'f32') return Math.fround(min) === min && Math.fround(max) === max;
  return true;
}

/** A captured numeric setting drag. Bounds come from the current host policy, not the
 * last rendered slider. Only UPDATE samples geometry; the shared receipt router owns commit. */
function drag(props, kind, bounds, axis = 'x', reverse = false) {
  if (kind !== 'i32' && kind !== 'f32' && kind !== 'f64') throw new TypeError('Unsupported slider wire kind.');
  if ((axis !== 'x' && axis !== 'y') || typeof reverse !== 'boolean') throw new TypeError('Invalid slider axis.');
  const event = props?.event;
  if (typeof event?.action !== 'string' || event.action.includes(':')) return null;
  const min = bounds?.min, max = bounds?.max;
  const valid = validBounds(kind, min, max);
  if (!valid) {
    if (event.type === 'dragBegin') return null;
    // A previous accepted preview must not commit after the range was withdrawn.
    if (event.type === 'dragEnd') return settingControl.cancelEdit(props);
  }
  return settingControl.dragScalar(props, kind, update => valid
    ? range.pointerValue(kind, update.event, min, max, axis, reverse) : null);
}

export const slider = Object.freeze({ define, drag });
