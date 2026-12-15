/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent, validateOwnedDecoration } from './control.js';
import { range } from './range.js';
import { settingControl } from './setting-control.js';

const DEFINITION_FIELDS = new Set(['arrangement', 'motions', 'presentValue', 'presentStep']);
const SLOTS = new Set(['leading', 'label', 'trailing']);

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(`${name} must be boolean.`);
  return value;
}

// Composite guards are evaluated for custom modifiers, including an outer semantic wrapper.
// A style-only modifier may change the shell layout, but not the input owners or their order.
function member(node, action, disabled) {
  return { node, key: node.key, type: node.type, action, disabled,
    state: node.props.stateValues, motions: node.props.stateMotions };
}

function guardMember(expected) {
  const { node, key, type, action, disabled, state, motions } = expected;
  const props = node.props;
  if (node.key !== key || node.type !== type || props.stateValues !== state || props.stateMotions !== motions) {
    throw new TypeError('Stepper modifiers must preserve member identity and signals.');
  }
  if (action === undefined) {
    if (props.interactive !== false || props.pointerEvents !== 'none' || Object.keys(node.events).length) {
      throw new TypeError('Stepper display must remain passive.');
    }
    validateOwnedDecoration(node);
  } else if (node.type !== 'button' || props.interactive !== true || props.disabled !== disabled ||
      props.stateValues?.disabled !== disabled ||
      (props.pointerEvents != null && props.pointerEvents !== 'auto') ||
      (props.stateSource !== undefined && props.stateSource !== 'self') || node.events.click !== action ||
      Object.keys(node.events).some(name => name !== 'click' && node.events[name] != null)) {
    throw new TypeError('Stepper modifiers must preserve controlled activation.');
  } else revalidateOwnedComponent(node);
}

function guardStepperRoot(node, expected) {
  validateOwnedShell(node, expected.children);
  if (expected.steps !== null) {
    const group = node.children[1];
    if (group.key !== 'steps' || group.type !== 'column') throw new TypeError('Stepper must preserve its step group.');
    validateOwnedShell(group, expected.steps);
  }
  for (const owned of expected.members) guardMember(owned);
}

/**
 * Defines a controlled number display with independent native increment/decrement actions.
 * Availability is authoritative input; each action must revalidate it at dispatch time.
 * Arrangement is fixed per definition so neither activation owner changes parent on update.
 */
function defineFamily(id, definition, editable) {
  if (typeof id !== 'string' || !id.trim()) throw new TypeError('Stepper ID must be nonblank.');
  if (!definition || typeof definition !== 'object' || Array.isArray(definition)) {
    throw new TypeError('Stepper definition must be an object.');
  }
  for (const key of Object.keys(definition)) {
    if (!DEFINITION_FIELDS.has(key) && !(editable && key === 'focusMotions')) throw new TypeError(`Unknown stepper definition field: ${key}`);
  }
  const { arrangement = 'inline', motions, presentValue, presentStep, focusMotions } = definition;
  if (arrangement !== 'inline' && arrangement !== 'stacked') throw new TypeError('Unknown stepper arrangement.');
  if (typeof presentValue !== 'function' || typeof presentStep !== 'function') {
    throw new TypeError('Stepper requires value and step presentations.');
  }
  const Step = control.defineButton('@stepper:step:' + id, 'action', { motions, present: presentStep });
  const Value = editable
    ? control.defineButton('@number-field:value:' + id, 'action', { motions: focusMotions,
        present: (props, scope) => presentValue(props.snapshot, scope) })
    : ui.component('@stepper:value:' + id, {}, (props, scope) =>
        control.decoration(presentValue(props.snapshot, scope)));
  const stacked = arrangement === 'stacked';
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    if (props.value !== null && !Number.isFinite(props.value)) throw new TypeError('Stepper value must be finite or null.');
    const disabled = flag(props.disabled, 'Stepper disabled');
    const readOnly = flag(props.readOnly, 'Stepper readOnly');
    const reducedMotion = flag(props.reducedMotion, 'Stepper reducedMotion');
    const canIncrement = flag(props.canIncrement, 'Stepper canIncrement');
    const canDecrement = flag(props.canDecrement, 'Stepper canDecrement');
    for (const name of ['onClick', 'onSecondaryClick', 'onAuxiliaryClick']) {
      if (props[name] !== undefined) throw new TypeError('Reserved numeric control action: ' + name);
    }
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
    const onFocus = editable ? props.onFocus : undefined;
    if (editable && (typeof props.text !== 'string' || typeof onFocus !== 'string' || !onFocus.trim())) {
      throw new TypeError('Number field requires host text and a focus action reference.');
    }
    const decrementDisabled = blocked || !canDecrement, incrementDisabled = blocked || !canIncrement;
    const decrement = Step({ key: 'decrement', direction: 'decrement', stepper: props,
      onClick: onDecrement, disabled: decrementDisabled, reducedMotion });
    const increment = Step({ key: 'increment', direction: 'increment', stepper: props,
      onClick: onIncrement, disabled: incrementDisabled, reducedMotion });
    const value = editable
      ? Value({ snapshot: props, onClick: onFocus, disabled: blocked, reducedMotion,
          children: scope.children, slots: scope.slots })
      : Value({ snapshot: props, children: scope.children, slots: scope.slots });
    const steps = stacked ? [increment, decrement] : null;
    const children = stacked ? [value, ui.column({ key: 'steps', style: props.stepGroupStyle,
      interactive: false, pointerEvents: 'none', children: steps })] : [decrement, value, increment];
    const root = ui.row({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children });
    return guardComponentRoot(root, guardStepperRoot, {children: captureOwnedChildren(children),
      steps: steps === null ? null : captureOwnedChildren(steps), members: [
      member(decrement, onDecrement, decrementDisabled), member(value, onFocus, blocked),
      member(increment, onIncrement, incrementDisabled),
    ]});
  });
}

export const stepper = Object.freeze({ define: (id, definition) => defineFamily(id, definition, false) });

/** The decision contains a complete editor token, not the latest textInput fragment. */
function focused(props, kind, decide) {
  if (kind !== 'i32' && kind !== 'i64' && kind !== 'f32' && kind !== 'f64') {
    throw new TypeError('Unknown numeric editor kind.');
  }
  if (typeof decide !== 'function') throw new TypeError('Expected numeric editor decision function.');
  return settingControl.focusedScalar(props, kind, current => {
    const decision = decide(current);
    if (decision === null || typeof decision !== 'object' || Array.isArray(decision)) return null;
    switch (decision.type) {
      case 'apply': {
        if (typeof decision.text !== 'string') return null;
        const value = range.parseValue(kind, decision.text);
        return value === null ? null : { type: 'apply', value };
      }
      case 'preview':
        if (decision.text !== null && typeof decision.text !== 'string') return null;
        return { type: 'preview', value: range.parseValue(kind, decision.text) };
      case 'begin': case 'commit': case 'cancel':
        return { type: decision.type };
      default: return null;
    }
  });
}

/** The host supplies the exact draft text and owns all focus/edit/commit policy. */
export const numberField = Object.freeze({ define: (id, definition) => defineFamily(id, definition, true), focused });
