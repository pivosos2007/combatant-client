/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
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

function passive(node, ancestors) {
  if (!node || !DECORATION_TYPES.has(node.type) || !Array.isArray(node.children)) {
    throw new TypeError('Control presentation must contain normalized decorative nodes.');
  }
  if (ancestors?.has(node)) throw new TypeError('Cyclic control decoration.');
  const props = record(node.props, 'Decoration props');
  const events = record(node.events, 'Decoration events');
  if (props.interactive === true) throw new TypeError('Control decoration cannot own input.');
  for (const event in events) {
    if (own(events, event) && events[event] != null) throw new TypeError('Control decoration cannot own actions.');
  }
  let children = node.children;
  if (children.length) {
    const path = ancestors ?? new Set();
    if (path.size >= MAX_DECORATION_DEPTH) throw new RangeError('Control decoration nesting limit exceeded.');
    path.add(node);
    try {
      for (let i = 0; i < node.children.length; i++) {
        const child = passive(node.children[i], path);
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
    return ui.modify(root, motion(reduced));
  });
}

export const control = Object.freeze({
  defineButton,
  decoration(node) { return ui.modify(node, passive); },
});
