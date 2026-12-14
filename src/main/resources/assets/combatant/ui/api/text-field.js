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

function requireFocus(props) {
  requireAction(props.onFocus);
  for (const key of ['onClick', 'onSecondaryClick', 'onAuxiliaryClick']) {
    if (props[key] !== undefined) throw new TypeError('Reserved text control action: ' + key);
  }
}

function requireText(props) {
  if (typeof props.value !== 'string' || typeof props.text !== 'string') {
    throw new TypeError('Text control requires host value and draft strings.');
  }
  requireFocus(props);
}

function defineText(id, definition, native = false) {
  record(definition, 'Text field definition');
  for (const key of Object.keys(definition)) {
    if (key !== 'present' && key !== 'motions') throw new TypeError('Unknown text field definition field: ' + key);
  }
  const { present, motions } = definition;
  if (typeof present !== 'function') throw new TypeError('Text field requires a presentation.');
  const Focus = control.defineButton(id, 'action', { motions, present });
  return function textFieldPresentation(props) {
    record(props, 'Text field props');
    let editor;
    if (native) {
      requireFocus(props);
      if (Object.hasOwn(props, 'value') || Object.hasOwn(props, 'text')) {
        throw new TypeError('Native text field does not accept a value or draft.');
      }
      editor = readEditorState(props.editor);
    } else requireText(props);
    const disabled = flag(props.disabled, 'disabled');
    const readOnly = flag(props.readOnly, 'readOnly');
    return Focus({ ...props, ...(native ? { editor } : {}), readOnly,
      disabled: disabled || readOnly, onClick: props.onFocus });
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
const MAX_EDITOR_TEXT_UNITS = 16384; // UiControlEvent.Text.MAX_UTF16_UNITS.
const MAX_I64 = (1n << 63n) - 1n;
const EDITOR_REVISIONS = ['textRevision', 'shapeRevision', 'compositionRevision', 'sourceRevision'];
const EDITOR_FLAGS = ['composing', 'dirty', 'canUndo', 'canRedo', 'leadingAffinity'];
const EDITOR_ACTIVE = [...EDITOR_REVISIONS, 'anchor', 'caret', ...EDITOR_FLAGS];
const EDITOR_RESULTS = new Set(['PREVIEWED', 'COMMITTED', 'CANCELLED', 'STALE', 'UNAVAILABLE',
  'READ_ONLY', 'INVALID', 'NO_PREVIEW', 'FAILED', 'BEGUN', 'OUT_OF_ORDER', 'BUSY']);
const NO_EDITOR = Object.freeze({ available: false, editing: false });

function editorLong(value, positive = false) {
  return typeof value === 'number' ? Number.isSafeInteger(value) && value >= (positive ? 1 : 0)
    : typeof value === 'bigint' && value >= (positive ? 1n : 0n) && value <= MAX_I64;
}

function editorField(source, name) {
  // Read the original tracked snapshot, including absent fields.
  const value = source[name];
  return Object.hasOwn(source, name) ? value : undefined;
}

/** Projects only native editor metadata, never a draft or preedit. A null source
 * denotes retirement; an unavailable lease is distinct from a terminal lease. */
function readEditorState(source) {
  if (source === null) return null;
  if (source === undefined || typeof source !== 'object' || Array.isArray(source)) {
    throw new TypeError('Invalid native editor snapshot.');
  }
  const available = editorField(source, 'available');
  const editing = editorField(source, 'editing');
  const generation = editorField(source, 'generation');
  const result = editorField(source, 'result');
  if (typeof available !== 'boolean' || typeof editing !== 'boolean' || (!available && editing)) {
    throw new TypeError('Invalid native editor lease state.');
  }
  if (!available) {
    if (generation !== undefined || result !== undefined) throw new TypeError('Unavailable editor lease is not redacted.');
  } else if (!editorLong(generation, true) || (result !== undefined && !EDITOR_RESULTS.has(result))) {
    throw new TypeError('Invalid native editor generation or result.');
  }
  if (!editing) {
    for (const name of EDITOR_ACTIVE) {
      if (editorField(source, name) !== undefined) throw new TypeError('Inactive editor lease is not redacted.');
    }
    if (!available) return NO_EDITOR;
  }
  const view = { available, editing, generation };
  if (result !== undefined) view.result = result;
  if (editing) {
    for (const name of EDITOR_REVISIONS) {
      const value = editorField(source, name);
      if (!editorLong(value, name !== 'sourceRevision')) throw new TypeError('Invalid native editor revision.');
      view[name] = value;
    }
    for (const name of ['anchor', 'caret']) {
      const value = editorField(source, name);
      if (!Number.isInteger(value) || value < 0 || value > MAX_EDITOR_TEXT_UNITS) {
        throw new TypeError('Invalid native editor selection offset.');
      }
      view[name] = value;
    }
    for (const name of EDITOR_FLAGS) {
      const value = editorField(source, name);
      if (typeof value !== 'boolean') throw new TypeError('Invalid native editor flag.');
      view[name] = value;
    }
  }
  return Object.freeze(view);
}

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
export const textField = Object.freeze({ define: (id, definition) => defineText(id, definition),
  defineNative: (id, definition) => defineText(id, definition, true), readEditorState, replaceSelection });
/** The clear owner remains mounted while unavailable; canClear is authoritative host input. */
export const searchField = Object.freeze({ define: defineSearch });
