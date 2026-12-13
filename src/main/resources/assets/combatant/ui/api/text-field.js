/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';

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
  validateOwnedShell(node, expected);
  for (const child of node.children) revalidateOwnedComponent(child);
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
    const onFocus = props.onFocus, onClear = props.onClear, canClear = props.canClear;
    Object.freeze(props);
    const focus = Focus({ key: 'focus', snapshot: props, disabled: blocked, reducedMotion,
      onClick: onFocus, children: scope.children, slots: scope.slots });
    const clear = Clear({ key: 'clear', snapshot: props, disabled: blocked || !canClear,
      reducedMotion, onClick: onClear });
    const root = ui.row({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children: [focus, clear] });
    return guardComponentRoot(root, guardSearch, captureOwnedChildren(root.children));
  });
}

const MAX_TEXT_UNITS = 65536; // UiSettingEditCommand.MAX_TEXT_UNITS.
// In Unicode mode the surrogate range matches only unpaired UTF-16 code units.
const UNPAIRED_SURROGATE = /[\ud800-\udfff]/u;

function splitsSurrogate(text, offset) {
  if (offset === 0 || offset === text.length) return false;
  const before = text.charCodeAt(offset - 1), after = text.charCodeAt(offset);
  return before >= 0xd800 && before <= 0xdbff && after >= 0xdc00 && after <= 0xdfff;
}

/** Replaces an explicit host-supplied UTF-16 range; no selection/caret state is retained.
 * Invalid ranges, malformed Unicode and oversize results are rejected, never truncated. */
function replaceSelection(text, selection, insertion, maxUnits = MAX_TEXT_UNITS) {
  if (typeof text !== 'string' || text.length > MAX_TEXT_UNITS ||
      typeof insertion !== 'string' || insertion.length > MAX_TEXT_UNITS ||
      selection === null || typeof selection !== 'object' || Array.isArray(selection) ||
      !Number.isInteger(maxUnits) || maxUnits < 0 || maxUnits > MAX_TEXT_UNITS) return null;
  const {start, end} = selection;
  if (!Number.isInteger(start) || !Number.isInteger(end) || start < 0 || start > end || end > text.length ||
      text.length - (end - start) + insertion.length > maxUnits ||
      splitsSurrogate(text, start) || splitsSurrogate(text, end) ||
      UNPAIRED_SURROGATE.test(text) || UNPAIRED_SURROGATE.test(insertion)) return null;
  if (start === end && insertion.length === 0) return text;
  return text.slice(0, start) + insertion + text.slice(end);
}

/** Text is supplied by the host. Native activation requests focus; it does not edit the draft. */
export const textField = Object.freeze({ define: defineText, replaceSelection });
/** The clear owner remains mounted while unavailable; canClear is authoritative host input. */
export const searchField = Object.freeze({ define: defineSearch });
