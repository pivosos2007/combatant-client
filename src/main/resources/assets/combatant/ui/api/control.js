/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { interaction } from './interaction.js';

const DEFINITION_FIELDS = ['defaults', 'motions', 'present'];
const PRESENTATION_FIELDS = ['style', 'class', 'children'];
const KINDS = new Set(['action', 'icon', 'toggle', 'checkbox', 'radio']);
const SLOTS = new Set(['leading', 'label', 'trailing']);
const DECORATION_TYPES = new Set(['panel', 'row', 'column', 'stack', 'text', 'image',
  'svg', 'shape', 'connector', 'vector', 'path', 'item', 'spacer', 'divider']);
const RESERVED_DEFAULTS = new Set(['key', 'children', 'slots', 'modifiers', 'onClick',
  'onSecondaryClick', 'onAuxiliaryClick', 'disabled', 'selected', 'indeterminate', 'reducedMotion']);
const ACTION_SIGNALS = ['disabled'];
const TOGGLE_SIGNALS = [...ACTION_SIGNALS, 'selected'];
const CHECKBOX_SIGNALS = [...TOGGLE_SIGNALS, 'indeterminate'];
const ACTION_MOTIONS = ['hover', 'press', 'focus', 'focusVisible', ...ACTION_SIGNALS];
const TOGGLE_MOTIONS = [...ACTION_MOTIONS, 'selected'];
const CHECKBOX_MOTIONS = [...TOGGLE_MOTIONS, 'indeterminate'];
const ACTION_STATES = [Object.freeze({ disabled: false }), Object.freeze({ disabled: true })];
const TOGGLE_STATES = [
  Object.freeze({ disabled: false, selected: false }), Object.freeze({ disabled: true, selected: false }),
  Object.freeze({ disabled: false, selected: true }), Object.freeze({ disabled: true, selected: true }),
];
const CHECKBOX_STATES = [false, true].flatMap(indeterminate =>
  TOGGLE_STATES.map(state => Object.freeze({ ...state, indeterminate })));
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

function record(value, label) {
  if (value === null || typeof value !== 'object') throw new TypeError(`${label} must be a plain object.`);
  const prototype = Object.getPrototypeOf(value);
  if (prototype !== Object.prototype && prototype !== null) throw new TypeError(`${label} must be a plain object.`);
  return value;
}

function fields(value, allowed, label) {
  record(value, label);
  for (const key in value) {
    if (own(value, key) && !allowed.includes(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}

function boolean(value, label) {
  if (typeof value !== 'boolean') throw new TypeError(`${label} must be boolean.`);
  return value;
}

function actionReference(value, name, optional = false) {
  if (optional && value === undefined) return value;
  if (typeof value !== 'string' || !value.trim()) {
    throw new TypeError(`Button ${name} must reference a registered action.`);
  }
  return value;
}

// Native hit testing visits descendants even when their parent is passive.
const MAX_DECORATION_DEPTH = 256;
const NORMALIZED_FIELDS = new Set(['type', 'key', 'class', 'style', 'props', 'events', 'meta', 'children']);

function normalizedFields(node) {
  for (const key of Object.keys(node)) {
    if (!NORMALIZED_FIELDS.has(key)) throw new TypeError('Control nodes must use normalized fields, not shorthand: ' + key);
  }
}

// Internal shared composition contract. Capture references and identity fields
// separately from the normalized child array, so in-place mutations cannot
// rewrite the expected keys or types. Only custom modifiers invoke validation.
export function captureOwnedChildren(children) {
  const expected = new Array(children.length * 3);
  for (let i = 0, offset = 0; i < children.length; i++, offset += 3) {
    const child = children[i];
    expected[offset] = child;
    expected[offset + 1] = child.key;
    expected[offset + 2] = child.type;
  }
  return expected;
}

export function validateOwnedShell(node, expected) {
  normalizedFields(node);
  const { disabled, stateValues } = node.props;
  if (node.props.interactive !== false || node.props.pointerEvents !== 'none' ||
      (disabled != null && disabled !== false) ||
      (stateValues != null && (typeof stateValues !== 'object' || Array.isArray(stateValues) ||
        (own(stateValues, 'disabled') && stateValues.disabled !== false))) ||
      Object.keys(node.events).length || node.children.length * 3 !== expected.length) {
    throw new TypeError('Control modifiers must preserve the passive shell.');
  }
  for (let i = 0, offset = 0; i < node.children.length; i++, offset += 3) {
    const child = node.children[i];
    if (child !== expected[offset] || child.key !== expected[offset + 1] || child.type !== expected[offset + 2]) {
      throw new TypeError('Control modifiers must preserve owned children and identities.');
    }
  }
}

const unchanged = node => node;

// Reuse existing component-specific guards rather than duplicating button or
// control invariants in each composition. Call only for owned activation roots,
// never for independent content panels or arbitrary application subtrees.
export function revalidateOwnedComponent(node) {
  ui.modify(node, unchanged);
}

function passive(node, ancestors, verifyOnly = false) {
  if (!node || !DECORATION_TYPES.has(node.type) || !Array.isArray(node.children)) {
    throw new TypeError('Control presentation must contain normalized decorative nodes.');
  }
  if (ancestors?.has(node)) throw new TypeError('Cyclic control decoration.');
  normalizedFields(node);
  const props = record(node.props, 'Decoration props');
  const events = record(node.events, 'Decoration events');
  if (props.interactive === true) throw new TypeError('Control decoration cannot own input.');
  for (const event in events) {
    if (own(events, event) && events[event] != null) throw new TypeError('Control decoration cannot own actions.');
  }
  if (verifyOnly && (props.interactive !== false || props.pointerEvents !== 'none')) {
    throw new TypeError('A modifier must preserve passive control decoration.');
  }
  let children = node.children;
  if (children.length) {
    const path = ancestors ?? new Set();
    if (path.size >= MAX_DECORATION_DEPTH) throw new RangeError('Control decoration nesting limit exceeded.');
    path.add(node);
    try {
      for (let i = 0; i < node.children.length; i++) {
        const child = passive(node.children[i], path, verifyOnly);
        if (child !== node.children[i]) {
          if (children === node.children) children = children.slice();
          children[i] = child;
        }
      }
    } finally {
      path.delete(node);
    }
  }
  const nextProps = props.interactive === false && props.pointerEvents === 'none'
    ? props : { ...props, interactive: false, pointerEvents: 'none' };
  return nextProps === props && children === node.children ? node : { ...node, props: nextProps, children };
}

// Shared verification for a passive value/label owned by a composite control.
export function validateOwnedDecoration(node) {
  passive(node, undefined, true);
}

function validateButtonRoot(node, expected) {
  normalizedFields(node);
  const props = node.props;
  if (props.interactive !== true || props.disabled !== expected.state.disabled ||
      (props.pointerEvents != null && props.pointerEvents !== 'auto') ||
      (props.stateSource !== undefined && props.stateSource !== 'self') ||
      props.stateMotions !== expected.motions || props.stateValues !== expected.state) {
    throw new TypeError('A modifier must preserve button activation and controlled state.');
  }
  const events = node.events;
  if (events.click !== expected.action || events.secondaryClick !== expected.secondary ||
      events.auxiliaryClick !== expected.auxiliary) {
    throw new TypeError('A modifier must preserve button action references.');
  }
  for (const event of Object.keys(events)) {
    if (event !== 'click' && event !== 'secondaryClick' && event !== 'auxiliaryClick' && events[event] != null) {
      throw new TypeError('A modifier cannot add button action references.');
    }
  }
  for (const child of node.children) passive(child, undefined, true);
}

/** @internal Preserve raw-key button admission while a retained host migrates to semantic components. */
export function guardOwnedButton(node) {
  const state = Object.freeze({ ...node.props.stateValues });
  const guarded = { ...node, props: { ...node.props, stateValues: state } };
  const expected = { state, motions: guarded.props.stateMotions, action: guarded.events.click,
    secondary: guarded.events.secondaryClick, auxiliary: guarded.events.auxiliaryClick };
  validateButtonRoot(guarded, expected);
  return guardComponentRoot(guarded, validateButtonRoot, expected);
}

/**
 * Defines a kit-specific presentation of a single native activation owner.
 * Selection and mixed state are controlled snapshots; click requests activation without changing them in JS.
 */
function defineButton(id, kind, definition) {
  if (!KINDS.has(kind)) throw new TypeError('Unknown button kind.');
  const { defaults = {}, motions, present } = fields(definition, DEFINITION_FIELDS, 'button definition');
  if (typeof present !== 'function') throw new TypeError('Button presentation must be a function.');
  for (const key of Object.keys(record(defaults, 'Button defaults'))) {
    if (RESERVED_DEFAULTS.has(key)) throw new TypeError(`Button default cannot own ${key}.`);
  }
  const checkbox = kind === 'checkbox';
  const selectable = checkbox || kind === 'radio' || kind === 'toggle';
  if (motions !== undefined) fields(motions, checkbox ? CHECKBOX_MOTIONS : selectable ? TOGGLE_MOTIONS : ACTION_MOTIONS, 'button motions');
  const motion = interaction.motionProfile({ motions,
    signals: checkbox ? CHECKBOX_SIGNALS : selectable ? TOGGLE_SIGNALS : ACTION_SIGNALS });
  const componentDefaults = { ...defaults, disabled: false, reducedMotion: false };
  if (checkbox) componentDefaults.indeterminate = false;
  return ui.component(id, componentDefaults, (props, scope) => {
    const disabled = boolean(props.disabled, 'disabled');
    const reduced = boolean(props.reducedMotion, 'reducedMotion');
    const action = actionReference(props.onClick, 'onClick');
    const secondary = actionReference(props.onSecondaryClick, 'onSecondaryClick', true);
    const auxiliary = actionReference(props.onAuxiliaryClick, 'onAuxiliaryClick', true);
    if (!selectable && props.selected !== undefined) throw new TypeError('Only selectable controls accept selected.');
    if (!checkbox && props.indeterminate !== undefined) throw new TypeError('Only a checkbox accepts indeterminate.');
    const selected = selectable ? boolean(props.selected, 'selected') : false;
    const indeterminate = checkbox ? boolean(props.indeterminate, 'indeterminate') : false;
    for (const name in scope.slots) {
      if (!SLOTS.has(name)) throw new TypeError(`Unknown button slot: ${name}`);
    }
    const index = (selected ? 2 : 0) + Number(disabled);
    const state = checkbox ? CHECKBOX_STATES[index + (indeterminate ? 4 : 0)]
      : selectable ? TOGGLE_STATES[index] : ACTION_STATES[index];
    const view = fields(present(props, scope), PRESENTATION_FIELDS, 'button presentation');
    const root = ui.button({ key: scope.key, class: view.class, style: view.style,
      disabled, interactive: true, onClick: action, onSecondaryClick: secondary,
      onAuxiliaryClick: auxiliary, stateValues: state, children: view.children });
    for (let i = 0; i < root.children.length; i++) root.children[i] = passive(root.children[i]);
    const node = ui.modify(root, motion(reduced));
    return guardComponentRoot(node, validateButtonRoot, {
      state, motions: node.props.stateMotions, action, secondary, auxiliary,
    });
  });
}

export const control = Object.freeze({
  defineButton,
  decoration(node) { return ui.modify(node, passive); },
});
