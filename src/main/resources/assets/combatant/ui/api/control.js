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
// The same immutable state record is reused for every render of a given combination.
// The index encodes disabled in bit 0, selected in bit 1, and mixed state in bit 2.
const ACTION_STATES = [Object.freeze({ disabled: false }), Object.freeze({ disabled: true })];
const TOGGLE_STATES = [
  Object.freeze({ disabled: false, selected: false }), Object.freeze({ disabled: true, selected: false }),
  Object.freeze({ disabled: false, selected: true }), Object.freeze({ disabled: true, selected: true }),
];
const CHECKBOX_STATES = [false, true].flatMap(indeterminate =>
  TOGGLE_STATES.map(state => Object.freeze({ ...state, indeterminate })));
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);
const FIELD_SETS = new WeakMap();

function allowedFields(allowed) {
  let set = FIELD_SETS.get(allowed);
  if (set === undefined) {
    set = new Set(allowed);
    FIELD_SETS.set(allowed, set);
  }
  return set;
}

function hasOwnKeys(value) {
  for (const key in value) {
    if (own(value, key)) return true;
  }
  return false;
}

/** Returns the original plain record; neither copies nor freezes its fields. */
function record(value, label) {
  if (value === null || typeof value !== 'object') throw new TypeError(`${label} must be a plain object.`);
  const prototype = Object.getPrototypeOf(value);
  if (prototype !== Object.prototype && prototype !== null) throw new TypeError(`${label} must be a plain object.`);
  return value;
}

/** Rejects unexpected own enumerable string fields of a plain record. */
function fields(value, allowed, label) {
  record(value, label);
  const allowedSet = allowedFields(allowed);
  for (const key in value) {
    if (own(value, key) && !allowedSet.has(key)) throw new TypeError(`Unknown ${label} field: ${key}`);
  }
  return value;
}

function boolean(value, label) {
  if (typeof value !== 'boolean') throw new TypeError(`${label} must be boolean.`);
  return value;
}

/**
 * Returns the authored action reference without resolving its native registration.
 * @param value - Reference string, or undefined for an optional action.
 * @param name - Field name for diagnostics.
 * @param optional - Whether omission is permitted.
 * @returns Unmodified reference or undefined for an omitted optional action.
 * @throws {TypeError} If a required reference is missing or the value is not a nonblank string.
 */
function actionReference(value, name, optional = false) {
  if (optional && value === undefined) return value;
  if (typeof value !== 'string' || !value.trim()) {
    throw new TypeError(`Button ${name} must reference a registered action.`);
  }
  return value;
}

// Bound the recursive walk of non-leaf decoration; native hit testing can visit descendants
// even when their parent has no activation target.
const MAX_DECORATION_DEPTH = 256;
const NORMALIZED_FIELDS = new Set(['type', 'key', 'class', 'style', 'props', 'events', 'meta', 'children']);

/** Rejects enumerable shorthand fields that would bypass normalized props/event checks. */
function normalizedFields(node) {
  for (const key in node) {
    if (own(node, key) && !NORMALIZED_FIELDS.has(key)) {
      throw new TypeError('Control nodes must use normalized fields, not shorthand: ' + key);
    }
  }
}

/**
 * Captures the ordered references, keys and types of a composition's direct owned children.
 * @internal
 * @param children - Normalized direct children before modifiers.
 * @returns Private flat triples; the caller must retain them unchanged for validation.
 * Separate key/type values detect in-place identity changes even when a child reference survives.
 */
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

/**
 * Validates a composition shell after a custom modifier without revalidating its child subtrees.
 * @internal
 * @param node - Modified normalized shell.
 * @param expected - Unchanged triples returned by captureOwnedChildren.
 * @throws {TypeError} If the shell acquires input, a disabling state, events, or changes the
 * ordered references or identities of its direct owned children.
 */
export function validateOwnedShell(node, expected) {
  normalizedFields(node);
  const { disabled, stateValues } = node.props;
  if (node.props.interactive !== false || node.props.pointerEvents !== 'none' ||
      (disabled != null && disabled !== false) ||
      (stateValues != null && (typeof stateValues !== 'object' || Array.isArray(stateValues) ||
        (own(stateValues, 'disabled') && stateValues.disabled !== false))) ||
      hasOwnKeys(node.events) || node.children.length * 3 !== expected.length) {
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

/**
 * Rechecks an owned activation root using its registered component guard.
 * @internal
 * @param node - Owned normalized root with a registered guard.
 * @throws {TypeError} If its root or guard contract is violated.
 * A root without a registered guard does not acquire one. Independent content panels are
 * outside this check; their input belongs to their own components.
 */
export function revalidateOwnedComponent(node) {
  ui.modify(node, unchanged);
}

/**
 * Makes every node in an allowed decorative subtree passive, or checks an already passive subtree.
 * @param node - Normalized decoration root.
 * @param ancestors - Current recursion path, not a global visited set.
 * @param verifyOnly - Require existing passive flags rather than introducing them.
 * @returns Original node when unchanged, otherwise a copy with
 * copied props and only those child arrays that require replacement.
 * @throws {TypeError} For non-decorative types, active input, actions, cycles or missing passive
 * flags in verification mode.
 * @throws {RangeError} If nested non-leaf decoration exceeds the recursion budget.
 */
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

/**
 * Requires a normalized passive decoration without changing it.
 * @internal
 * @param node - Value or label owned by a composition.
 * @throws {TypeError|RangeError} If the subtree violates the decoration contract.
 */
export function validateOwnedDecoration(node) {
  passive(node, undefined, true);
}

/**
 * Checks controlled state identity, action references and descendant passivity after custom modifiers.
 * Root type and key are checked by the shared modifier pipeline. Layout and paint are not frozen
 * by this guard; it does not register native actions or prove that their owner remains live.
 */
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
  for (const event in events) {
    if (own(events, event) && event !== 'click' && event !== 'secondaryClick' &&
        event !== 'auxiliaryClick' && events[event] != null) {
      throw new TypeError('A modifier cannot add button action references.');
    }
  }
  for (const child of node.children) passive(child, undefined, true);
}

/**
 * Attaches button validation to a normalized raw-key button used by a retained host.
 * @internal
 * @param node - Existing activation root with passive children.
 * @returns Shallow root/props copy with a frozen state-value record
 * and a registered guard; child and motion references are retained.
 * @throws {TypeError|RangeError} If the initial root violates the button contract.
 */
export function guardOwnedButton(node) {
  const state = Object.freeze({ ...node.props.stateValues });
  const guarded = { ...node, props: { ...node.props, stateValues: state } };
  const expected = { state, motions: guarded.props.stateMotions, action: guarded.events.click,
    secondary: guarded.events.secondaryClick, auxiliary: guarded.events.auxiliaryClick };
  validateButtonRoot(guarded, expected);
  return guardComponentRoot(guarded, validateButtonRoot, expected);
}

/**
 * Protects the invocation-local props and scope before invoking a presentation.
 * The semantic component already owns the top-level props record. Copy the ordered modifier
 * references first because the caller may still own the array and the component consumes it
 * after the presentation returns. Nested custom props and child nodes are not deep-frozen.
 * @param props - Private component invocation record after default resolution.
 * @param scope - Private normalized key, children and slots envelope.
 * @throws {TypeError} If modifiers is not a dense array of own data-function entries.
 */
function protectPresentationInputs(props, scope) {
  const modifiers = props.modifiers;
  if (modifiers != null) {
    if (!Array.isArray(modifiers)) throw new TypeError('Modifiers must be an array.');
    const captured = new Array(modifiers.length);
    for (let i = 0; i < captured.length; i++) {
      const entry = Object.getOwnPropertyDescriptor(modifiers, String(i));
      if (!entry || !own(entry, 'value') || typeof entry.value !== 'function') {
        throw new TypeError(`Invalid button modifier at index ${i}.`);
      }
      captured[i] = entry.value;
    }
    props.modifiers = Object.freeze(captured);
  }
  Object.freeze(props);
  Object.freeze(scope);
}

/**
 * Defines a kit-specific presentation of a single native activation owner.
 * Selection and mixed state are host-controlled snapshots; clicks reference native actions rather
 * than changing the JS value. The presentation runs synchronously with a shallow-frozen invocation
 * and normalized scope. Its result supplies only style, class and decorative children.
 * @param id - Semantic component identity; combined with the invocation's local key.
 * @param kind - Supported state/motion contract.
 * @param definition - Custom defaults, signal motions and presentation function.
 * @returns Reusable component factory producing a guarded native button root.
 * @throws {TypeError|RangeError} For invalid definitions, or at invocation for invalid state,
 * actions, slots, modifiers, presentation or decoration. No native registration is acquired.
 */
function defineButton(id, kind, definition) {
  if (!KINDS.has(kind)) throw new TypeError('Unknown button kind.');
  const { defaults = {}, motions, present } = fields(definition, DEFINITION_FIELDS, 'button definition');
  if (typeof present !== 'function') throw new TypeError('Button presentation must be a function.');
  const defaultFields = record(defaults, 'Button defaults');
  for (const key in defaultFields) {
    if (own(defaultFields, key) && RESERVED_DEFAULTS.has(key)) throw new TypeError(`Button default cannot own ${key}.`);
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
    protectPresentationInputs(props, scope);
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

/** Shared semantic button and passive-decoration authoring for retained UI kits. */
export const control = Object.freeze({
  defineButton,
  /**
   * Returns passive decoration with the same root identity through the shared modifier pipeline.
   * @param node - Normalized decorative root, without owned actions.
   * @returns The validated root or a copy with passive flags.
   * @throws {TypeError|RangeError} If the subtree or its existing component guard rejects the change.
   */
  decoration(node) { return ui.modify(node, passive); },
});
