/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control } from './control.js';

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

function requireAction(value) {
  if (typeof value !== 'string' || !value.trim()) throw new TypeError('Text control requires a native action reference.');
}

function requireText(props) {
  if (typeof props.value !== 'string' || typeof props.text !== 'string') {
    throw new TypeError('Text control requires host value and draft strings.');
  }
  requireAction(props.onFocus);
  for (const key of ['onClick', 'onSecondaryClick', 'onAuxiliaryClick']) {
    if (props[key] !== undefined) throw new TypeError('Reserved text control action: ' + key);
  }
}

function defineText(id, definition) {
  record(definition, 'Text field definition');
  for (const key of Object.keys(definition)) {
    if (key !== 'present' && key !== 'motions') throw new TypeError('Unknown text field definition field: ' + key);
  }
  const { present, motions } = definition;
  if (typeof present !== 'function') throw new TypeError('Text field requires a presentation.');
  const Focus = control.defineButton(id, 'action', { motions, present });
  return function textFieldPresentation(props) {
    record(props, 'Text field props');
    requireText(props);
    const disabled = flag(props.disabled, 'disabled');
    const readOnly = flag(props.readOnly, 'readOnly');
    return Focus({ ...props, readOnly, disabled: disabled || readOnly, onClick: props.onFocus });
  };
}

function guardSearch(node, expected) {
  const { disabled, stateValues } = node.props;
  if (node.props.interactive !== false || node.props.pointerEvents !== 'none' ||
      (disabled != null && disabled !== false) ||
      (stateValues != null && (typeof stateValues !== 'object' || Array.isArray(stateValues) ||
        (Object.hasOwn(stateValues, 'disabled') && stateValues.disabled !== false))) || Object.keys(node.events).length ||
      node.children.length !== 2 || node.children[0] !== expected[0] || node.children[1] !== expected[1]) {
    throw new TypeError('Search field modifiers must preserve the passive shell and activation children.');
  }
}

function defineSearch(id, definition) {
  record(definition, 'Search field definition');
  for (const key of Object.keys(definition)) {
    if (!['present', 'presentClear', 'motions', 'clearMotions'].includes(key)) {
      throw new TypeError('Unknown search field definition field: ' + key);
    }
  }
  const { present, presentClear, motions, clearMotions } = definition;
  if (typeof present !== 'function' || typeof presentClear !== 'function') {
    throw new TypeError('Search field requires focus and clear presentations.');
  }
  const Focus = control.defineButton('@search:focus:' + id, 'action', {
    motions, present: (props, scope) => present(props.snapshot, scope),
  });
  const Clear = control.defineButton('@search:clear:' + id, 'action', {
    motions: clearMotions, present: props => presentClear(props.snapshot),
  });
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    requireText(props);
    requireAction(props.onClear);
    if (typeof props.canClear !== 'boolean') throw new TypeError('Search field canClear must be boolean.');
    const disabled = flag(props.disabled, 'disabled');
    const readOnly = flag(props.readOnly, 'readOnly');
    const blocked = disabled || readOnly;
    const reducedMotion = flag(props.reducedMotion, 'reducedMotion');
    const focus = Focus({ key: 'focus', snapshot: props, disabled: blocked, reducedMotion,
      onClick: props.onFocus, children: scope.children, slots: scope.slots });
    const clear = Clear({ key: 'clear', snapshot: props, disabled: blocked || !props.canClear,
      reducedMotion, onClick: props.onClear });
    const root = ui.row({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children: [focus, clear] });
    return guardComponentRoot(root, guardSearch, [focus, clear]);
  });
}

/** Text is supplied by the host. Native activation requests focus; it does not edit the draft. */
export const textField = Object.freeze({ define: defineText });
/** The clear owner remains mounted while unavailable; canClear is authoritative host input. */
export const searchField = Object.freeze({ define: defineSearch });
