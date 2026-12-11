/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { control } from './control.js';

const DEFINITION_FIELDS = new Set(['arrangement', 'motions', 'presentValue', 'presentStep']);
const SLOTS = new Set(['leading', 'label', 'trailing']);

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(`${name} must be boolean.`);
  return value;
}

/**
 * Defines a controlled number display with independent native increment/decrement actions.
 * Availability is authoritative input; each action must revalidate it at dispatch time.
 * Arrangement is fixed per definition so neither activation owner changes parent on update.
 */
function define(id, definition) {
  if (typeof id !== 'string' || !id.trim()) throw new TypeError('Stepper ID must be nonblank.');
  if (!definition || typeof definition !== 'object' || Array.isArray(definition)) {
    throw new TypeError('Stepper definition must be an object.');
  }
  for (const key of Object.keys(definition)) {
    if (!DEFINITION_FIELDS.has(key)) throw new TypeError(`Unknown stepper definition field: ${key}`);
  }
  const { arrangement = 'inline', motions, presentValue, presentStep } = definition;
  if (arrangement !== 'inline' && arrangement !== 'stacked') throw new TypeError('Unknown stepper arrangement.');
  if (typeof presentValue !== 'function' || typeof presentStep !== 'function') {
    throw new TypeError('Stepper requires value and step presentations.');
  }
  const Step = control.defineButton('@stepper:step:' + id, 'action', { motions, present: presentStep });
  const Value = ui.component('@stepper:value:' + id, {}, (props, scope) =>
    control.decoration(presentValue(props.snapshot, scope)));
  const stacked = arrangement === 'stacked';
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    if (props.value !== null && !Number.isFinite(props.value)) throw new TypeError('Stepper value must be finite or null.');
    const disabled = flag(props.disabled, 'Stepper disabled');
    const readOnly = flag(props.readOnly, 'Stepper readOnly');
    const reducedMotion = flag(props.reducedMotion, 'Stepper reducedMotion');
    const canIncrement = flag(props.canIncrement, 'Stepper canIncrement');
    const canDecrement = flag(props.canDecrement, 'Stepper canDecrement');
    const onIncrement = props.onIncrement, onDecrement = props.onDecrement;
    if (typeof onIncrement !== 'string' || !onIncrement.trim() ||
        typeof onDecrement !== 'string' || !onDecrement.trim()) {
      throw new TypeError('Stepper actions must reference registered native actions.');
    }
    if (!stacked && props.stepGroupStyle !== undefined) throw new TypeError('stepGroupStyle requires stacked arrangement.');
    for (const name in scope.slots) {
      if (!SLOTS.has(name)) throw new TypeError(`Unknown stepper slot: ${name}`);
    }
    const blocked = disabled || readOnly;
    const decrement = Step({ key: 'decrement', direction: 'decrement', stepper: props,
      onClick: onDecrement, disabled: blocked || !canDecrement, reducedMotion });
    const increment = Step({ key: 'increment', direction: 'increment', stepper: props,
      onClick: onIncrement, disabled: blocked || !canIncrement, reducedMotion });
    const value = Value({ snapshot: props, children: scope.children, slots: scope.slots });
    const children = stacked ? [value, ui.column({ key: 'steps', style: props.stepGroupStyle,
      interactive: false, pointerEvents: 'none', children: [increment, decrement] })]
      : [decrement, value, increment];
    return ui.row({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children });
  });
}

export const stepper = Object.freeze({ define });
