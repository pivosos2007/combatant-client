/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { control } from './control.js';
import { range } from './range.js';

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

export const slider = Object.freeze({ define });
