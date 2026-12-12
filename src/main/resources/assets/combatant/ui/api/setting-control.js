/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, guardComponentRoot } from './ui.js';
import { actions } from './actions.js';
import { optionAccess, settings } from './settings.js';

// Fixed protocol reference; no additional action namespace, transport or model access.
const ACTION = '@mounted.settingEdit';
const KEY = /^[A-Za-z0-9_.-]{1,128}(?![\s\S])/;

function validateRoot(node) {
  if (node.events?.click !== ACTION || node.props?.interactive === false ||
      node.props?.pointerEvents === 'none') {
    throw new TypeError('Setting control must preserve its native root and mounted action.');
  }
}

/** Defines presentation only. The native document catalog authorizes the keyed model and input mode. */
function define(defaults, present) {
  if (typeof present !== 'function') throw new TypeError('Setting control presentation must be a function.');
  return ui.component('SettingControl', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const node = present(props, scope, ACTION);
    // Require one primitive activation root; another semantic root would change the lexical owner.
    if (node === null || typeof node !== 'object' || node.key !== scope.key) {
      throw new TypeError('Expected a native setting control root.');
    }
    validateRoot(node);
    return guardComponentRoot(node, validateRoot, undefined);
  });
}

/** Wrap an existing semantic kit root without replacing its library-owned root guard.
 * Hops count the kit identities below the new SettingControl, not native nodes.
 * The native catalog independently verifies the exact lexical depth before registration. */
function defineKit(hops, defaults, present) {
  if (!Number.isInteger(hops) || hops < 1 || hops > 255) throw new RangeError('Invalid setting kit depth.');
  if (typeof present !== 'function') throw new TypeError('Setting control presentation must be a function.');
  const action = `@mounted.${hops}.settingEdit`;
  return ui.component('SettingControl', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const node = present(props, scope, action);
    if (!node || typeof node.key !== 'string' || !node.key.startsWith('@component:') || node.key === scope.key ||
        node.events?.click !== action || node.props?.interactive === false || node.props?.pointerEvents === 'none') {
      throw new TypeError('Expected a semantic kit root with the mounted setting action.');
    }
    // ui.component retains the inner kit's guard when prefixing its semantic key.
    return node;
  });
}

/** One passive semantic owner with several descendant primary activations (stepper/group).
 * Hops count the exact identities below the owner, including a kit's own wrapper. */
function action(hops, argument) {
  if (typeof argument !== 'string' || !argument.length || argument.length > 512 ||
      /[\u0000-\u001f\u007f-\u009f]/u.test(argument) || argument.charCodeAt(argument.length - 1) <= 32) {
    throw new TypeError('Invalid setting activation argument.');
  }
  return actions.mounted('settingEdit', { hops, argument });
}

const NORMALIZED_FIELDS = new Set(['type', 'key', 'class', 'style', 'props', 'events', 'meta', 'children']);

function guardActionsRoot(node) {
  for (const key of Object.keys(node)) {
    if (!NORMALIZED_FIELDS.has(key)) throw new TypeError('Setting shell must use normalized fields.');
  }
  if (node.props?.interactive !== false || node.props?.pointerEvents !== 'none' ||
      Object.keys(node.events ?? {}).length) throw new TypeError('Setting activation shell must be passive.');
}

function defineActions(defaults, present) {
  if (typeof present !== 'function') throw new TypeError('Setting actions presentation must be a function.');
  return ui.component('SettingControlActions', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const node = present(props, scope, action);
    if (!node || typeof node.key !== 'string') throw new TypeError('Expected setting activation shell.');
    guardActionsRoot(node);
    // Do not replace an inner semantic kit's own root guard.
    return node.key === scope.key ? guardComponentRoot(node, guardActionsRoot, undefined) : node;
  });
}

function validateCatalogButton(node, controlled) {
  if (!node || node.type !== 'button' || typeof node.key !== 'string' || !node.key.startsWith('@component:') ||
      node.events?.click !== controlled.onClick || node.props?.interactive !== true ||
      (node.props?.pointerEvents != null && node.props.pointerEvents !== 'auto') ||
      (node.props?.stateSource !== undefined && node.props.stateSource !== 'self') ||
      node.props?.disabled !== controlled.disabled || node.props?.stateValues?.disabled !== controlled.disabled ||
      node.props?.stateValues?.selected !== controlled.selected ||
      Object.keys(node.events).some(name => name !== 'click' && node.events[name] != null)) {
    throw new TypeError('Setting kit must preserve its controlled primary activation and selection.');
  }
}

const unchanged = node => node;

function guardCatalogRoot(node, members, revalidate = true) {
  guardActionsRoot(node);
  const { disabled, stateValues } = node.props;
  if ((disabled != null && disabled !== false) ||
      (stateValues != null && (typeof stateValues !== 'object' || Array.isArray(stateValues) ||
        (Object.hasOwn(stateValues, 'disabled') && stateValues.disabled !== false)))) {
    throw new TypeError('Setting shell cannot disable its activation owners.');
  }
  if (node.children.length !== members.length) throw new TypeError('Setting shell must preserve its members.');
  for (let i = 0; i < members.length; i++) {
    const { node: member, controlled, key } = members[i];
    const child = node.children[i];
    // Do not let a shell modifier replace a validated kit with a lookalike key/action.
    // Kit-local visual changes belong to the kit presentation, not the outer shell.
    if (child !== member || child.key !== key) throw new TypeError('Setting shell must preserve the validated member and identity.');
    validateCatalogButton(child, controlled);
    // Reuse a kit guard without importing its module into the catalog source set.
    if (revalidate) ui.modify(child, unchanged);
  }
}

function catalogShell(defaults, layout, present) {
  if (Object.hasOwn(defaults, 'state')) throw new TypeError('Setting state cannot be a presentation default.');
  return ui.component('SettingControlActions', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const entries = present(props, scope);
    for (const entry of entries) entry.key = entry.node.key;
    const node = layout({key: scope.key, interactive: false, pointerEvents: 'none',
      children: entries.map(entry => entry.node)});
    guardCatalogRoot(node, entries, false);
    return guardComponentRoot(node, guardCatalogRoot, entries);
  });
}

/** Retains the catalog owner across bootstrap and redaction, with one controlled kit child.
 * Hops count semantic identities below the passive owner. The host must authorize CLICK. */
function defineToggle(hops, defaults, present) {
  if (!Number.isInteger(hops) || hops < 1 || hops > 255) throw new RangeError('Invalid setting kit depth.');
  if (typeof present !== 'function') throw new TypeError('Setting toggle presentation must be a function.');
  const reference = action(hops, 'toggle');
  return catalogShell(defaults, ui.row, (props, scope) => {
    const value = props.state?.available === true ? settings.catalogToggle(props.state, reference) : null;
    if (value === null) return [];
    const controlled = Object.freeze(value);
    const node = present(props, scope, controlled);
    validateCatalogButton(node, controlled);
    return [{node, controlled}];
  });
}

const SLIDER_KINDS = new Set(['int', 'float', 'double']);

function guardUnavailableControl(node) {
  if (node.type !== 'button' || node.props?.disabled !== true || node.props?.interactive !== false ||
      node.props?.pointerEvents !== 'none' || node.events?.click !== ACTION ||
      Object.keys(node.events).some(name => name !== 'click' && node.events[name] != null) ||
      node.children.length !== 0) {
    throw new TypeError('Unavailable setting control must preserve its inert mounted root.');
  }
}

/** Single native primary route; bootstrap/redaction keep the outer semantic identity. */
function defineSingleOwner(hops, defaults, project, present) {
  if (!Number.isInteger(hops) || hops < 1 || hops > 255) throw new RangeError('Invalid setting kit depth.');
  if (typeof present !== 'function') throw new TypeError('Setting presentation must be a function.');
  if (Object.hasOwn(defaults, 'state')) throw new TypeError('Setting state cannot be a presentation default.');
  const reference = `@mounted.${hops}.settingEdit`;
  return ui.component('SettingControl', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const controlled = props.state?.available === true ? project(props, reference) : null;
    if (controlled === null) {
      const node = ui.button({key: scope.key, style: {width: 0, height: 0}, disabled: true,
        interactive: false, pointerEvents: 'none', onClick: ACTION});
      guardUnavailableControl(node);
      return guardComponentRoot(node, guardUnavailableControl, undefined);
    }
    const node = present(props, scope, Object.freeze(controlled));
    if (!node || node.type !== 'button' || typeof node.key !== 'string' ||
        !node.key.startsWith('@component:') || node.key === scope.key || node.events?.click !== reference ||
        node.props?.interactive !== true || node.props?.pointerEvents === 'none' ||
        node.props?.disabled !== controlled.disabled || node.props?.stateValues?.disabled !== controlled.disabled ||
        Object.keys(node.events).some(name => name !== 'click' && node.events[name] != null)) {
      throw new TypeError('Setting kit must preserve its native primary activation and disabled state.');
    }
    return node;
  });
}

/** A single catalog owner for the shared slider. Bounds are supplied by the host; an active
 * draft does not disable the drag owner. The unavailable root contains no value or kit. */
function defineSlider(kind, hops, defaults, present) {
  if (!SLIDER_KINDS.has(kind)) throw new TypeError('Unsupported catalog slider kind.');
  for (const name of ['min', 'max']) {
    if (Object.hasOwn(defaults, name)) throw new TypeError('Slider ' + name + ' cannot be a presentation default.');
  }
  return defineSingleOwner(hops, defaults, (props, reference) => {
    const current = settings.read(kind, props.state);
    const {min, max} = props;
    if (!Number.isFinite(min) || !Number.isFinite(max) || min > max) {
      throw new TypeError('Setting slider requires finite ordered host bounds.');
    }
    const readOnly = !current.writable;
    return {value: current.display, min, max, readOnly,
      disabled: readOnly || min === max, editing: current.editing, onClick: reference};
  }, present);
}

/** The TEXT route carries committed Unicode input. Text/caret editing policy remains host-owned.
 * Value and draft are distinct; a writable draft keeps its focus owner enabled. */
function defineTextField(hops, defaults, present) {
  for (const name of ['value', 'text', 'editing', 'readOnly', 'disabled', 'onFocus', 'onClick',
    'onSecondaryClick', 'onAuxiliaryClick']) {
    if (Object.hasOwn(defaults, name)) throw new TypeError('Text ' + name + ' cannot be a presentation default.');
  }
  return defineSingleOwner(hops, defaults, (props, reference) => {
    const current = settings.read('string', props.state);
    if (!scalarValue('text', current.committed) || !scalarValue('text', current.display)) return null;
    const readOnly = !current.writable;
    return {value: current.committed, text: current.display, editing: current.editing,
      readOnly, disabled: readOnly, onFocus: reference};
  }, present);
}

// The kit's outer semantic key is the member key, not its index in the current projection.
function hasMemberKey(node, key) {
  const match = /^@component:([1-9][0-9]*):/.exec(node.key);
  if (!match) return false;
  const typeEnd = match[0].length + Number(match[1]);
  return node.key.startsWith(`:${key.length}:${key}:`, typeEnd);
}

/** One CLICK owner for an explicitly ordered set of authorized BooleanGroup options.
 * Reasons are localized by the host before presentation. Unknown options never reach the kit. */
function defineGroup(hops, defaults, present) {
  if (!Number.isInteger(hops) || hops < 1 || hops > 255) throw new RangeError('Invalid setting kit depth.');
  if (typeof present !== 'function') throw new TypeError('Setting group presentation must be a function.');
  for (const name of ['options', 'reasons']) {
    if (Object.hasOwn(defaults, name)) throw new TypeError('Group ' + name + ' cannot be a presentation default.');
  }
  return catalogShell(defaults, ui.column, (props, scope) => {
    const state = props.state;
    if (state?.available !== true || typeof state.writable !== 'boolean' ||
        typeof state.editing !== 'boolean' || (state.editing && !state.writable)) return [];
    if (!Array.isArray(props.options) || props.options.length > 256) throw new TypeError('Invalid group option order.');
    const seen = new Set(), entries = [];
    for (const key of props.options) {
      if (typeof key !== 'string' || !key.trim() || key.length > 256 || seen.has(key)) {
        throw new TypeError('Invalid or duplicate group option key.');
      }
      seen.add(key);
      if (optionAccess(state, key) === 'UNAVAILABLE') continue;
      let reference;
      try { reference = action(hops, key); }
      catch { continue; } // no representable native activation reference for this key
      const value = settings.groupOption(state, key, reference);
      if (value === null) continue;
      const readOnly = value.access !== 'WRITABLE';
      const reason = readOnly && props.reasons != null && Object.hasOwn(props.reasons, value.access)
        ? props.reasons[value.access] : null;
      if (readOnly && (typeof reason !== 'string' || !reason.trim())) {
        throw new TypeError('Missing localized read-only reason: ' + value.access);
      }
      const controlled = Object.freeze({...value, key, readOnly, reason});
      const node = present(props, scope, controlled);
      validateCatalogButton(node, controlled);
      if (!hasMemberKey(node, key)) throw new TypeError('Setting group kit must use the option key.');
      entries.push({node, controlled});
    }
    return entries;
  });
}

const MAX_I64 = (1n << 63n) - 1n;
function correlation(value, positive) {
  if (typeof value === 'number') return Number.isSafeInteger(value) && value >= (positive ? 1 : 0);
  return typeof value === 'bigint' && value >= (positive ? 1n : 0n) && value <= MAX_I64;
}

function activationArgument(reference) {
  if (typeof reference !== 'string') return null;
  const match = /^@mounted(?:\.([1-9][0-9]{0,2}))?\.settingEdit:([\s\S]+)$/.exec(reference);
  if (match === null || (match[1] !== undefined && Number(match[1]) > 255)) return null;
  try { return action(match[1] === undefined ? 0 : Number(match[1]), match[2]) === reference ? match[2] : null; }
  catch { return null; }
}

function settingReference(reference) {
  if (typeof reference !== 'string') return false;
  if (reference.includes(':')) return activationArgument(reference) !== null;
  const match = /^@mounted(?:\.([1-9][0-9]{0,2}))?\.settingEdit$/.exec(reference);
  return match !== null && match[0] === reference && (match[1] === undefined || Number(match[1]) <= 255);
}

function phaseAllowed(event, operation) {
  if (!event || !settingReference(event.action)) return false;
  switch (event.type) {
    case 'pointerClick': return event.button === 0;
    // Native CLICK activation is a semantic press, not a pointer event.
    case 'activate': return operation === 'apply';
    case 'keyDown': case 'textInput': return true;
    case 'dragBegin': return event.button === 0 && operation === 'begin';
    case 'dragUpdate': return event.button === 0 && operation === 'preview';
    case 'dragEnd': return event.button === 0 && (operation === 'commit' || operation === 'cancel');
    default: return false;
  }
}

function commandContext(props, operation, editing) {
  return props?.writable === true && props.editing === editing &&
    correlation(props.bindingId, true) && correlation(props.sequence, true) &&
    correlation(props.revision, false) && correlation(props.editId, editing) &&
    (editing || props.editId === 0 || props.editId === 0n) && phaseAllowed(props.event, operation);
}

function idlePrimary(props) {
  return commandContext(props, 'apply', false) &&
    (props.event.type === 'pointerClick' || props.event.type === 'activate');
}

// Match admitted scalar wire domains. Model-specific range, step and text normalization stay native.
function scalarValue(kind, value) {
  switch (kind) {
    case 'boolean': return typeof value === 'boolean';
    case 'i32': return Number.isInteger(value) && value >= -2147483648 && value <= 2147483647;
    case 'i64': return typeof value === 'number' ? Number.isSafeInteger(value) :
      typeof value === 'bigint' && value >= -MAX_I64 - 1n && value <= MAX_I64;
    case 'f32': return typeof value === 'number' && Number.isFinite(Math.fround(value));
    case 'f64': return typeof value === 'number' && Number.isFinite(value);
    case 'text': return typeof value === 'string' && value.length <= 65536;
    default: return false;
  }
}

function scalarContext(props, kind) {
  return scalarValue(kind, props.committed) && scalarValue(kind, props.display);
}

/** A single complete scalar replacement. The supplied kind must match the host declaration. */
function applyScalar(props, kind, value) {
  if (!commandContext(props, 'apply', false) || !scalarContext(props, kind) || !scalarValue(kind, value)) return null;
  return ['apply', props.bindingId, props.sequence, props.revision, kind, value];
}

/** Begins from the current model revision; an existing native or command draft blocks admission. */
function beginEdit(props) {
  if (!commandContext(props, 'begin', false)) return null;
  return ['begin', props.bindingId, props.sequence, props.revision];
}

/** An invalid proposal deliberately emits a typed null preview to clear the previous draft. */
function previewScalar(props, kind, value) {
  if (!commandContext(props, 'preview', true) || !scalarContext(props, kind)) return null;
  return ['preview', props.bindingId, props.sequence, props.editId, kind, scalarValue(kind, value) ? value : null];
}

function finishEdit(props, operation) {
  if (!commandContext(props, operation, true)) return null;
  return [operation, props.bindingId, props.sequence, props.editId];
}

/** Builds one Apply from the current callback for defineToggle's primary activation. */
function toggleBoolean(props) {
  if (!idlePrimary(props) || typeof props.committed !== 'boolean' ||
      activationArgument(props.event.action) !== 'toggle') return null;
  return applyScalar(props, 'boolean', !props.committed);
}

/** Builds a complete group proposal from the freshly admitted callback, never a render view. */
function toggleOption(props, key) {
  if (!idlePrimary(props) || typeof key !== 'string' || !props.committed ||
      typeof props.committed !== 'object' || Array.isArray(props.committed) ||
      !Object.hasOwn(props.committed, key) || typeof props.committed[key] !== 'boolean') return null;
  if (activationArgument(props.event.action) !== key) return null;
  const pairs = Object.entries(props.committed);
  if (pairs.length > 256 || pairs.some(([name, value]) => !name.trim() || name.length > 256 || typeof value !== 'boolean')) return null;
  for (const pair of pairs) if (pair[0] === key) pair[1] = !pair[1];
  return ['apply', props.bindingId, props.sequence, props.revision, 'boolean-group', pairs];
}

/** The exact option is recovered from the admitted action, not an earlier rendered index. */
function toggleGroupOption(props) {
  const key = activationArgument(props?.event?.action);
  return key === null ? null : toggleOption(props, key);
}

export const settingControl = Object.freeze({ define, defineKit, defineActions, defineToggle, defineGroup, defineSlider, defineTextField,
  action, optionAccess, toggleBoolean, toggleOption, toggleGroupOption, applyScalar, beginEdit, previewScalar,
  commitEdit: props => finishEdit(props, 'commit'), cancelEdit: props => finishEdit(props, 'cancel') });
