/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { ui, guardComponentRoot, extendComponentRootGuard } from './ui.js';
import { control, validateOwnedDecoration } from './control.js';
import { actions } from './actions.js';
import { collection } from './collection.js';
import { optionAccess, readCompositePresentation, settings } from './settings.js';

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

function validateKitRoute(node, action) {
  if (node.events?.click !== action || node.props?.interactive === false ||
      node.props?.pointerEvents === 'none') {
    throw new TypeError('Setting kit must preserve its mounted activation.');
  }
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
    return extendComponentRootGuard(node, validateKitRoute, action);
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
    return extendComponentRootGuard(node, guardActionsRoot, undefined);
  });
}

function validateCatalogButton(node, expected) {
  if (!node || typeof node.key !== 'string' || !node.key.startsWith('@component:') ||
      (expected.localKey !== undefined && !hasMemberKey(node, expected.localKey)) ||
      node.props?.stateValues?.selected !== expected.selected) {
    throw new TypeError('Setting kit must preserve its semantic identity and controlled selection.');
  }
  validatePrimaryRoot(node, expected.reference, expected.disabled);
}

// Capture ownership at the presentation boundary. Do not retain the controlled
// snapshot (which can include an entire committed/display collection) in a guard.
function catalogMember(node, controlled, localKey) {
  const entry = {node, key: node?.key, localKey, reference: controlled.onClick,
    disabled: controlled.disabled, selected: controlled.selected};
  validateCatalogButton(node, entry);
  return entry;
}

const unchanged = node => node;

function guardCatalogPassive(node) {
  guardActionsRoot(node);
  const { disabled, stateValues } = node.props;
  if ((disabled != null && disabled !== false) ||
      (stateValues != null && (typeof stateValues !== 'object' || Array.isArray(stateValues) ||
        (Object.hasOwn(stateValues, 'disabled') && stateValues.disabled !== false)))) {
    throw new TypeError('Setting shell cannot disable its activation owners.');
  }
}

function guardCatalogRoot(node, members, revalidate = true) {
  guardCatalogPassive(node);
  if (node.children.length !== members.length) throw new TypeError('Setting shell must preserve its members.');
  for (let i = 0; i < members.length; i++) guardCatalogEntry(node.children[i], members[i], revalidate);
}

function guardCatalogEntry(child, entry, revalidate) {
  // Do not let a shell modifier replace a validated kit with a lookalike key/action.
  // Kit-local visual changes belong to the kit presentation, not the outer shell.
  if (child !== entry.node || child.key !== entry.key) {
    throw new TypeError('Setting shell must preserve the validated member and identity.');
  }
  if (entry.rowMembers !== undefined) {
    if (child.type !== 'row') throw new TypeError('Setting action row must preserve its root type.');
    guardCatalogRoot(child, entry.rowMembers, revalidate);
  } else if (entry.decoration === true) {
    validateOwnedDecoration(child);
  } else {
    validateCatalogButton(child, entry);
    if (revalidate) ui.modify(child, unchanged);
  }
}

function catalogShell(defaults, layout, present) {
  if (Object.hasOwn(defaults, 'state')) throw new TypeError('Setting state cannot be a presentation default.');
  return ui.component('SettingControlActions', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    const entries = present(props, scope);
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
    return [catalogMember(node, controlled)];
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

// Shared across scalar, composite and passive catalog shells. Even custom semantic
// kits without a library guard must have one primary owner and passive descendants.
function validatePrimaryRoot(node, reference, disabled) {
  for (const key of Object.keys(node)) {
    if (!NORMALIZED_FIELDS.has(key)) throw new TypeError('Setting kit must use normalized fields.');
  }
  if (node.type !== 'button' || node.events?.click !== reference ||
      node.props?.interactive !== true ||
      (node.props?.pointerEvents != null && node.props.pointerEvents !== 'auto') ||
      (node.props?.stateSource !== undefined && node.props.stateSource !== 'self') ||
      node.props?.disabled !== disabled || node.props?.stateValues?.disabled !== disabled ||
      Object.keys(node.events).some(name => name !== 'click' && node.events[name] != null)) {
    throw new TypeError('Setting kit must preserve its native primary activation and disabled state.');
  }
  for (const child of node.children) validateOwnedDecoration(child);
}

function validateSingleOwner(node, expected) {
  validatePrimaryRoot(node, expected.reference, expected.disabled);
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
    if (!node || typeof node.key !== 'string' || !node.key.startsWith('@component:') || node.key === scope.key) {
      throw new TypeError('Expected a semantic kit root for the setting control.');
    }
    const expected = {reference, disabled: controlled.disabled};
    validateSingleOwner(node, expected);
    return extendComponentRootGuard(node, validateSingleOwner, expected);
  });
}

/** A single catalog owner for the shared slider. Bounds are supplied by the host; an active
 * draft does not disable the drag owner. The unavailable root contains no value or kit. */
function defineSlider(kind, hops, defaults, present) {
  if (!SLIDER_KINDS.has(kind)) throw new TypeError('Unsupported catalog slider kind.');
  rejectDefaults(defaults, ['min', 'max', 'value', 'editing', 'readOnly', 'disabled', 'onClick',
    'onSecondaryClick', 'onAuxiliaryClick']);
  return defineSingleOwner(hops, defaults, (props, reference) => {
    const current = settings.read(kind, props.state);
    const {min, max} = props;
    // NumberValue bounds have the declared native scalar type, not arbitrary binary64 values.
    const wireKind = kind === 'int' ? 'i32' : kind === 'float' ? 'f32' : 'f64';
    if (!scalarValue(wireKind, min) || !scalarValue(wireKind, max) || min > max ||
        (kind === 'float' && (Math.fround(min) !== min || Math.fround(max) !== max))) {
      throw new TypeError('Setting slider requires ordered host bounds of kind ' + kind + '.');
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

const COMPOSITE_KINDS = new Set(['color', 'string-list', 'color-list', 'cooldown-rules', 'gradient']);
const COMPOSITE_RESERVED = ['committed', 'value', 'editing', 'readOnly', 'disabled', 'onClick',
  'onSecondaryClick', 'onAuxiliaryClick'];

function rejectDefaults(defaults, fields) {
  for (const field of fields) {
    if (Object.hasOwn(defaults, field)) throw new TypeError('Setting ' + field + ' cannot be a presentation default.');
  }
}

/** One primary gesture owner for a host-declared composite value. The kit may display a
 * whole collection or gradient, but must not introduce secondary activation owners.
 * An active native draft remains interactive; unavailability invokes no presentation. */
function defineComposite(kind, hops, defaults, present) {
  if (!COMPOSITE_KINDS.has(kind)) throw new TypeError('Unsupported composite setting kind.');
  rejectDefaults(defaults, COMPOSITE_RESERVED);
  return defineSingleOwner(hops, defaults, (props, reference) => {
    const current = readCompositePresentation(kind, props.state);
    const readOnly = !current.writable;
    return {committed: current.committed, value: current.display, editing: current.editing,
      readOnly, disabled: readOnly, onClick: reference};
  }, present);
}

/** One fixed channel per catalog declaration. Hue hint is host data; changing the channel
 * during a captured gesture would reinterpret coordinates, so it is fixed at definition. */
function defineColorChannel(channel, hops, defaults, present) {
  if (channel !== 'hue' && channel !== 'alpha' && channel !== 'area') {
    throw new TypeError('Unsupported setting color channel.');
  }
  rejectDefaults(defaults, [...COMPOSITE_RESERVED, 'channel', 'hueHint', 'supportsAlpha', 'rainbow']);
  return defineSingleOwner(hops, defaults, (props, reference) =>
    settings.catalogColorChannel(props.state, channel, props.hueHint, reference), present);
}

// The kit's outer semantic key is the member key, not its index in the current projection.
function hasMemberKey(node, key) {
  const match = /^@component:([1-9][0-9]*):/.exec(node.key);
  if (!match) return false;
  const typeEnd = match[0].length + Number(match[1]);
  return node.key.startsWith(`:${key.length}:${key}:`, typeEnd);
}

function requireCompositeActions(kind, hops, defaults, present, reserved) {
  if (!COMPOSITE_KINDS.has(kind)) throw new TypeError('Unsupported composite setting kind.');
  if (!Number.isInteger(hops) || hops < 1 || hops > 255) throw new RangeError('Invalid setting kit depth.');
  if (typeof present !== 'function') throw new TypeError('Composite action presentation must be a function.');
  rejectDefaults(defaults, [...COMPOSITE_RESERVED, 'members', 'intent', 'selected', ...reserved]);
}

function requireGradientStopId(stopId) {
  if (typeof stopId !== 'string' || BLANK_ENTRY.test(stopId) || stopId.length > 64) {
    throw new TypeError('Invalid gradient stop ID.');
  }
}

function projectedGradientStop(display, stopId) {
  const stop = display.stops.find(entry => entry?.id === stopId);
  if (stop === undefined) return null;
  if (!Number.isFinite(stop.position) || stop.position < 0 || stop.position > 1 ||
      !colorValue(stop) || (!display.supportsAlpha && (stop.argb >>> 24) !== 255) ||
      (!display.supportsRainbow && stop.rainbow)) {
    throw new TypeError('Invalid projected gradient stop.');
  }
  return stop;
}

/** One fixed stop ID per DRAG catalog declaration, using the existing scalar slider kit.
 * Missing stops retain the inert bootstrap owner; a new stop ID requires a new owner.
 * The native gradient proposal validates endpoint coverage and the complete ordered source. */
function defineGradientStopPosition(stopId, hops, defaults, present) {
  requireGradientStopId(stopId);
  rejectDefaults(defaults, [...COMPOSITE_RESERVED, 'stopId', 'min', 'max', 'argb', 'rainbow']);
  return defineSingleOwner(hops, defaults, (props, reference) => {
    const current = readCompositePresentation('gradient', props.state);
    const stop = projectedGradientStop(current.display, stopId);
    if (stop === null) return null;
    const readOnly = !current.writable;
    return {stopId, value: stop.position, min: 0, max: 1, argb: stop.argb, rainbow: stop.rainbow,
      editing: current.editing, readOnly, disabled: readOnly, onClick: reference};
  }, present);
}

/** Fixed stop and channel for one native gradient DRAG owner. No local color draft. */
function defineGradientStopColorChannel(stopId, channel, hops, defaults, present) {
  requireGradientStopId(stopId);
  if (channel !== 'hue' && channel !== 'alpha' && channel !== 'area') {
    throw new TypeError('Unsupported gradient stop color channel.');
  }
  rejectDefaults(defaults, [...COMPOSITE_RESERVED, 'stopId', 'channel', 'hueHint', 'supportsAlpha', 'rainbow']);
  return defineSingleOwner(hops, defaults, (props, reference) => {
    const current = readCompositePresentation('gradient', props.state);
    const stop = projectedGradientStop(current.display, stopId);
    if (stop === null) return null;
    if (!Number.isFinite(props.hueHint)) throw new TypeError('Invalid gradient stop hue hint.');
    const {supportsAlpha} = current.display;
    const readOnly = !current.writable;
    return {stopId, value: stop.argb, rainbow: stop.rainbow, supportsAlpha, channel,
      hueHint: props.hueHint, editing: current.editing, readOnly,
      disabled: readOnly || (channel === 'alpha' && !supportsAlpha), onClick: reference};
  }, present);
}

/** One fixed entry and channel per native ColorListDeclaration DRAG owner.
 * Inherited rows present the current semantic fallback without materializing an override. */
function defineColorListEntryChannel(entryId, channel, hops, defaults, present) {
  if (typeof entryId !== 'string' || BLANK_ENTRY.test(entryId) || entryId.length > 256) {
    throw new TypeError('Invalid color-list entry ID.');
  }
  if (channel !== 'hue' && channel !== 'alpha' && channel !== 'area') {
    throw new TypeError('Unsupported color-list entry channel.');
  }
  rejectDefaults(defaults, [...COMPOSITE_RESERVED, 'entryId', 'inherited', 'channel', 'hueHint',
    'supportsAlpha', 'rainbow']);
  return defineSingleOwner(hops, defaults, (props, reference) => {
    const current = readCompositePresentation('color-list', props.state);
    const {entries, fallback, supportsAlpha} = current.display;
    const entry = entries.find(row => row?.id === entryId);
    if (entry === undefined) return null;
    if (!Object.hasOwn(entry, 'override') || (entry.override !== null && !colorValue(entry.override))) {
      throw new TypeError('Invalid projected color-list entry.');
    }
    const inherited = entry.override === null;
    const value = inherited ? fallback : entry.override;
    if (!colorValue(value) || (!supportsAlpha && (value.argb >>> 24) !== 255) ||
        !Number.isFinite(props.hueHint)) {
      throw new TypeError('Invalid projected color-list color or hue hint.');
    }
    const readOnly = !current.writable;
    return {entryId, inherited, value: value.argb, rainbow: value.rainbow, supportsAlpha, channel,
      hueHint: props.hueHint, editing: current.editing, readOnly,
      disabled: readOnly || (channel === 'alpha' && !supportsAlpha), onClick: reference};
  }, present);
}

// Keys are local to the physical parent. Intents are unique throughout the setting owner.
function compositeMembers(current, members, hops, intents, present, windowed = false) {
  if (!Array.isArray(members)) throw new TypeError('Composite action members must be an array.');
  const keys = new Set(), entries = [];
  const {editing, writable} = current;
  const snapshot = windowed ? {} : {committed: current.committed, value: current.display};
  for (let i = 0; i < members.length; i++) {
    if (!Object.hasOwn(members, i) || !recordValue(members[i])) {
      throw new TypeError('Missing or invalid composite action member.');
    }
    const {key, intent, disabled, selected} = members[i];
    if (typeof key !== 'string' || !key.trim() || keys.has(key) || intents.has(intent) ||
        typeof disabled !== 'boolean' || (selected !== undefined && typeof selected !== 'boolean')) {
      throw new TypeError('Invalid or duplicate composite action member.');
    }
    const reference = action(hops, intent);
    keys.add(key);
    intents.add(intent);
    const controlled = Object.freeze({key, intent, ...snapshot, editing, readOnly: !writable,
      disabled: disabled || !writable || editing, selected, onClick: reference});
    const node = present(controlled);
    const entry = catalogMember(node, controlled, key);
    // Both the member and shell guards use the same compact expectation.
    extendComponentRootGuard(node, validateCatalogButton, entry);
    entries.push(entry);
  }
  return entries;
}

/** A stable passive CLICK owner for explicitly projected discrete composite actions.
 * Each member owns one primary activation; arguments are opaque intents, not write authority.
 * The host still admits the whole proposal against the fresh callback and native model policy. */
function defineCompositeActions(kind, hops, defaults, present) {
  requireCompositeActions(kind, hops, defaults, present, []);
  return catalogShell(defaults, ui.column, (props, scope) => {
    const current = readCompositePresentation(kind, props.state);
    return current === null ? [] : compositeMembers(current, props.members, hops, new Set(),
      controlled => present(props, scope, controlled));
  });
}

function compositeRow(current, row, members, hops, intents, props, scope, presentRow, presentMember, windowed = false) {
  const rowMembers = compositeMembers(current, members, hops, intents,
    controlled => presentMember(props, scope, row, controlled), windowed);
  const body = presentRow(props, scope, row);
  if (body !== null) {
    const node = control.decoration(ui.column({key: 'body', children: body}));
    rowMembers.unshift({node, key: node.key, decoration: true});
  }
  const node = ui.row({key: 'row:' + row.key, interactive: false, pointerEvents: 'none',
    children: rowMembers.map(entry => entry.node)});
  return {node, key: node.key, rowMembers};
}

/** Eager keyed rows inside one CLICK owner. Rows are passive primitive nodes, not semantic
 * wrappers: they add no lexical hop. Only their validated member kits own activation. */
function defineCompositeRows(kind, hops, defaults, presentRow, presentMember) {
  requireCompositeActions(kind, hops, defaults, presentMember, ['rows']);
  if (typeof presentRow !== 'function') throw new TypeError('Composite row presentation must be a function.');
  return catalogShell(defaults, ui.column, (props, scope) => {
    const current = readCompositePresentation(kind, props.state);
    if (current === null) return [];
    const {rows} = props;
    if (!Array.isArray(rows)) throw new TypeError('Composite action rows must be an array.');
    const keys = new Set(), intents = new Set(), entries = [];
    for (let i = 0; i < rows.length; i++) {
      if (!Object.hasOwn(rows, i) || !recordValue(rows[i])) throw new TypeError('Missing or invalid composite row.');
      const row = rows[i];
      const {key} = row;
      if (typeof key !== 'string' || !key.trim() || keys.has(key)) throw new TypeError('Invalid or duplicate composite row key.');
      keys.add(key);
      entries.push(compositeRow(current, row, row.members, hops, intents, props, scope, presentRow, presentMember));
    }
    return entries;
  });
}

function virtualAccess(access) {
  if (access === null) return null;
  if (!recordValue(access) || Object.hasOwn(access, 'committed') || Object.hasOwn(access, 'display')) {
    throw new TypeError('Expected compact virtual composite access, not a complete setting view.');
  }
  if (access.available === false) return null;
  if (access.available !== true || typeof access.writable !== 'boolean' ||
      typeof access.editing !== 'boolean' || (access.editing && !access.writable)) {
    throw new TypeError('Invalid virtual composite access projection.');
  }
  return {editing: access.editing, writable: access.writable};
}

function guardVirtualCatalog(node, expected, revalidate = true) {
  guardCatalogPassive(node);
  const {scroll, key, wrappers, entries} = expected;
  if (node.children.length !== 1 || node.children[0] !== scroll || scroll.key !== key ||
      scroll.children.length !== wrappers.length) throw new TypeError('Setting shell must preserve its native viewport.');
  // The existing virtual guard owns index keys, geometry and scroll policy. Only
  // the extra catalog row/member invariants belong to this outer shell.
  if (revalidate) ui.modify(scroll, unchanged);
  for (let i = 0; i < wrappers.length; i++) {
    const wrapper = scroll.children[i];
    if (wrapper !== wrappers[i].node || wrapper.key !== wrappers[i].key || wrapper.type !== 'column') {
      throw new TypeError('Setting shell must preserve its indexed row.');
    }
    guardCatalogPassive(wrapper);
    if (wrapper.children.length !== 1) throw new TypeError('Setting indexed row must preserve its member.');
    guardCatalogEntry(wrapper.children[0], entries[i], revalidate);
  }
}

/** A passive CLICK catalog owner surrounding the existing native virtual scroll owner.
 * Rows and access flags must be projected from one native source revision. The window
 * never needs the full committed/display payload; the native callback supplies it.
 * Project members from each visible host row exactly once, without transporting JS intents
 * or duplicating their encoding in Java. The projector is declaration-owned, not host data. */
function defineCompositeVirtualRows(kind, id, hops, defaults, projectMembers, presentRow, presentMember) {
  if (kind !== 'string-list' && kind !== 'color-list' && kind !== 'cooldown-rules') {
    throw new TypeError('Virtual composite rows require a collection setting kind.');
  }
  requireCompositeActions(kind, hops, defaults, presentMember, ['rows', 'access']);
  if (hops < 2) throw new RangeError('Virtual composite actions include the viewport semantic identity.');
  if (Object.hasOwn(defaults, 'state')) throw new TypeError('Setting state cannot be a presentation default.');
  if (typeof projectMembers !== 'function' || typeof presentRow !== 'function') {
    throw new TypeError('Virtual composite rows require a member projector and row presentation.');
  }
  const Window = collection.virtual(id, 'y', row => {
    if (!recordValue(row) || typeof row.key !== 'string' || !row.key.trim() ||
        !Object.hasOwn(row, 'data') || Object.hasOwn(row, 'members')) {
      throw new TypeError('Expected a keyed virtual row payload, not precomputed action members.');
    }
    return row.key;
  }, (row, _key, context) => {
    const {current, intents, props, scope, entries} = context;
    const entry = compositeRow(current, row, projectMembers(row), hops, intents, props, scope,
      presentRow, presentMember, true);
    entries.push(entry);
    return entry.node;
  });
  return ui.component('SettingControlActions', defaults, (props, scope) => {
    if (typeof props.key !== 'string' || !KEY.test(props.key)) throw new TypeError('Invalid setting control key.');
    if (scope.children.length || Object.keys(scope.slots).length || Object.hasOwn(props, 'state')) {
      throw new TypeError('Virtual composite shell owns its window and receives only projected access.');
    }
    const current = virtualAccess(props.access);
    const {rows, viewportStyle, viewportClass, scrollbar, wheelStep, smoothScroll} = props;
    if (!Array.isArray(rows) || (current === null && rows.length !== 0)) {
      throw new TypeError('Unavailable virtual composite source must supply an empty window.');
    }
    const entries = [];
    const scroll = Window({key: 'viewport', items: rows, context: {current, intents: new Set(), props, scope, entries},
      style: viewportStyle, class: viewportClass, scrollbar, wheelStep, smoothScroll});
    const node = ui.column({key: scope.key, interactive: false, pointerEvents: 'none', children: scroll});
    const expected = {scroll, key: scroll.key, entries,
      wrappers: scroll.children.map(node => ({node, key: node.key}))};
    guardVirtualCatalog(node, expected, false);
    return guardComponentRoot(node, guardVirtualCatalog, expected);
  });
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
      entries.push(catalogMember(node, controlled, key));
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
    // Begin consumes its own sequence as the edit identity. All subsequent commands
    // must use a later sequence. Mixed validated Number/BigInt comparisons are exact.
    (editing ? props.sequence > props.editId : props.editId === 0 || props.editId === 0n) &&
    phaseAllowed(props.event, operation);
}

function idlePrimary(props) {
  return commandContext(props, 'apply', false) &&
    (props.event.type === 'pointerClick' || props.event.type === 'activate');
}

/** Returns the opaque intent of a fresh idle CLICK activation, never from a render snapshot. */
function primaryIntent(props) {
  return idlePrimary(props) ? activationArgument(props.event.action) : null;
}

/** Route a discrete row activation against the latest committed full source. No rendered
 * index, presentation permission flag or caller-supplied payload is used for this Apply. */
function applyCollectionIntent(props, kind) {
  const intent = primaryIntent(props);
  if (intent === null) return null;
  const operation = settings.collectionIntentOperation(kind, intent);
  if (operation === null) return null;
  const proposal = settings.collectionProposal(kind, props.committed, operation);
  return proposal === null ? null : applyComposite(props, kind, proposal);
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

function previewCommand(props, kind, wire) {
  return ['preview', props.bindingId, props.sequence, props.editId, kind, wire];
}

function scalarProposal(kind, value) {
  return scalarValue(kind, value) ? value : null;
}

/** An invalid proposal deliberately emits a typed null preview to clear the previous draft. */
function previewScalar(props, kind, value) {
  if (!commandContext(props, 'preview', true) || !scalarContext(props, kind)) return null;
  return previewCommand(props, kind, scalarProposal(kind, value));
}

// Java String.isBlank uses Character.isWhitespace, not ECMAScript trim.
const BLANK_ENTRY = /^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]*$/u;

function colorValue(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value) &&
    Object.hasOwn(value, 'argb') && scalarValue('i32', value.argb) &&
    Object.hasOwn(value, 'rainbow') && typeof value.rainbow === 'boolean';
}

// Match the native bounded ordered replacement, retaining exact UTF-16 entries.
function stringList(value, copy) {
  if (!Array.isArray(value) || value.length > 256) return null;
  const seen = new Set(), result = copy ? [] : value;
  for (let i = 0; i < value.length; i++) {
    if (!Object.hasOwn(value, i)) return null;
    const entry = value[i];
    if (typeof entry !== 'string' || entry.length > 256 || BLANK_ENTRY.test(entry) || seen.has(entry)) return null;
    seen.add(entry);
    if (copy) result.push(entry);
  }
  return result;
}

function recordValue(value) {
  return value !== null && typeof value === 'object' && !Array.isArray(value);
}

function boundedInteger(value, min, max) {
  return Number.isInteger(value) && value >= min && value <= max;
}

// The visitor returns the original row on validation or a detached wire tuple on lowering.
function orderedRows(value, idLimit, visit, copy, min = 0, max = 256) {
  if (!Array.isArray(value) || value.length < min || value.length > max) return null;
  const seen = new Set(), result = copy ? [] : value;
  for (let i = 0; i < value.length; i++) {
    if (!Object.hasOwn(value, i)) return null;
    const row = value[i];
    if (!recordValue(row) || !Object.hasOwn(row, 'id')) return null;
    const id = row.id;
    if (typeof id !== 'string' || id.length > idLimit || BLANK_ENTRY.test(id) || seen.has(id)) return null;
    const lowered = visit(row, i, value.length, copy);
    if (lowered === null) return null;
    seen.add(id);
    if (copy) result.push(lowered);
  }
  return result;
}

function colorListEntry(row, _index, _count, copy) {
  if (!Object.hasOwn(row, 'override') || (row.override !== null && !colorValue(row.override))) return null;
  const override = row.override;
  return copy ? [row.id, override === null ? null : [override.argb, override.rainbow]] : row;
}

function colorList(value, copy) {
  return orderedRows(value, 256, colorListEntry, copy);
}

function colorListSnapshot(value) {
  return recordValue(value) && colorValue(value.fallback) && typeof value.supportsAlpha === 'boolean' &&
    correlation(value.listRevision, false) && correlation(value.fallbackRevision, false) &&
    colorList(value.entries, false) !== null;
}

const RULE_SCOPES = new Set(['always', 'pvp_only', 'pvp_grace']);
const RULE_TRIGGERS = new Set(['interact_accept', 'consume_finish', 'totem_pop']);
const RULE_BLOCK_MODES = new Set(['none', 'cooldown', 'window', 'any']);

function cooldownRule(row, _index, _count, copy) {
  if (typeof row.enabled !== 'boolean' || !boundedInteger(row.seconds, 0, 3600) ||
      !boundedInteger(row.uses, 1, 64) || !boundedInteger(row.windowSeconds, 0, 3600) ||
      !RULE_SCOPES.has(row.scope) || !RULE_TRIGGERS.has(row.trigger) || !RULE_BLOCK_MODES.has(row.blockMode)) return null;
  return copy ? [row.id, row.enabled, row.seconds, row.uses, row.windowSeconds, row.scope, row.trigger, row.blockMode] : row;
}

function cooldownRules(value, copy) {
  return orderedRows(value, 256, cooldownRule, copy);
}

function gradientCapabilities(value) {
  return recordValue(value) && boundedInteger(value.maxStops, 2, 256) &&
    typeof value.supportsAlpha === 'boolean' && typeof value.supportsRainbow === 'boolean';
}

function gradient(value, capabilities, copy) {
  if (!recordValue(value) || typeof value.enabled !== 'boolean' ||
      typeof value.angleDegrees !== 'number' || !(value.angleDegrees >= 0 && value.angleDegrees <= 360)) return null;
  let last = -1;
  const stops = orderedRows(value.stops, 64, (row, index, count, lower) => {
    const position = row.position;
    if (typeof position !== 'number' || !(position >= 0 && position <= 1) ||
        position < last || (index === 0 && position !== 0) || (index === count - 1 && position !== 1) ||
        !colorValue(row) || (!capabilities.supportsAlpha && (row.argb >>> 24) !== 255) ||
        (!capabilities.supportsRainbow && row.rainbow)) return null;
    last = position;
    return lower ? [row.id, position, row.argb, row.rainbow] : row;
  }, copy, 2, capabilities.maxStops);
  return stops === null ? null : copy ? [value.enabled, value.angleDegrees, stops] : value;
}

function compositeContext(props, kind) {
  const {committed, display} = props;
  switch (kind) {
    case 'color':
      return colorValue(committed) && colorValue(display) &&
        Object.hasOwn(committed, 'supportsAlpha') && Object.hasOwn(display, 'supportsAlpha') &&
        typeof committed.supportsAlpha === 'boolean' && committed.supportsAlpha === display.supportsAlpha;
    case 'string-list':
      return stringList(committed, false) !== null && (display === committed || stringList(display, false) !== null);
    case 'color-list':
      return colorListSnapshot(committed) && (display === committed || colorListSnapshot(display)) &&
        committed.supportsAlpha === display.supportsAlpha;
    case 'cooldown-rules':
      return cooldownRules(committed, false) !== null && (display === committed || cooldownRules(display, false) !== null);
    case 'gradient':
      return gradientCapabilities(committed) && gradientCapabilities(display) &&
        committed.maxStops === display.maxStops && committed.supportsAlpha === display.supportsAlpha &&
        committed.supportsRainbow === display.supportsRainbow && gradient(committed, committed, false) !== null &&
        (display === committed || gradient(display, committed, false) !== null);
    default: return false;
  }
}

function compositeProposal(kind, value, committed) {
  switch (kind) {
    case 'color': return colorValue(value) ? [value.argb, value.rainbow] : null;
    case 'string-list': return stringList(value, true);
    case 'color-list': return colorList(value, true);
    case 'cooldown-rules': return cooldownRules(value, true);
    case 'gradient': return gradient(value, committed, true);
    default: return null;
  }
}

/** A complete semantic replacement from a fresh native callback; model normalization remains native. */
function applyComposite(props, kind, value) {
  if (!commandContext(props, 'apply', false) || !compositeContext(props, kind)) return null;
  const proposal = compositeProposal(kind, value, props.committed);
  return proposal === null ? null : ['apply', props.bindingId, props.sequence, props.revision, kind, proposal];
}

/** Invalid proposals clear the current draft. Unknown kinds or invalid callback contexts emit no command. */
function previewComposite(props, kind, value) {
  if (!commandContext(props, 'preview', true) || !compositeContext(props, kind)) return null;
  return previewCommand(props, kind, compositeProposal(kind, value, props.committed));
}

function finishEdit(props, operation) {
  if (!commandContext(props, operation, true)) return null;
  return [operation, props.bindingId, props.sequence, props.editId];
}

// PREVIEWED replies have editId=0; the active edit identity is in the fresh callback.
// Compare exact i64 values even across the Number/BigInt transport boundary.
function lastPreviewAccepted(props) {
  const receipt = props.previousReceipt;
  return receipt?.status === 'DELIVERED' && receipt.result === 'PREVIEWED' &&
    correlation(receipt.bindingId, true) && correlation(receipt.sequence, true) &&
    correlation(receipt.acceptedThrough, true) && (receipt.editId === 0 || receipt.editId === 0n) &&
    BigInt(receipt.bindingId) === BigInt(props.bindingId) &&
    BigInt(receipt.sequence) === BigInt(receipt.acceptedThrough) &&
    BigInt(receipt.sequence) + 1n === BigInt(props.sequence) &&
    BigInt(receipt.sequence) > BigInt(props.editId);
}

/** Captured single-owner drag. Invoke the proposal only for an admitted update; the native
 * final UPDATE is not reconstructed from END. No receipt or session state is retained here. */
function dragEdit(props, kind, propose, validate, lower) {
  if (typeof propose !== 'function') throw new TypeError('Expected drag proposal function.');
  const event = props?.event;
  if (typeof event?.action !== 'string' || event.action.includes(':')) return null;
  switch (event.type) {
    case 'dragBegin':
      return commandContext(props, 'begin', false) && validate(props, kind) ? beginEdit(props) : null;
    case 'dragUpdate':
      if (!commandContext(props, 'preview', true) || !validate(props, kind)) return null;
      return previewCommand(props, kind, lower(kind, propose(props), props.committed));
    case 'dragEnd':
      if (!commandContext(props, 'cancel', true)) return null;
      // A stale, invalid or missing final preview must never commit an older draft.
      // Native additionally verifies the captured origin, geometry and release position.
      return finishEdit(props, lastPreviewAccepted(props) && validate(props, kind) ? 'commit' : 'cancel');
    default: return null;
  }
}

function dragScalar(props, kind, propose) {
  return dragEdit(props, kind, propose, scalarContext, scalarProposal);
}

function dragComposite(props, kind, propose) {
  return dragEdit(props, kind, propose, compositeContext, compositeProposal);
}

/** One command per focused input callback. The editor decides semantic key/text operations;
 * native owns focus, text admission, ordering and the validity of the active draft.
 * Do not use previousReceipt as a commit fence here: intervening navigation can emit no command. */
function focusedEdit(props, kind, decide, validate, lower) {
  if (typeof decide !== 'function') throw new TypeError('Expected focused input decision function.');
  const event = props?.event;
  if (!event || typeof event.action !== 'string' || event.action.includes(':')) return null;
  const keyboard = event.type === 'keyDown';
  if (keyboard ? typeof event.repeat !== 'boolean' : event.type !== 'textInput' || typeof event.text !== 'string') return null;
  const editing = props.editing === true;
  if (!commandContext(props, editing ? 'preview' : 'apply', editing) || !validate(props, kind)) return null;
  const decision = decide(props);
  if (!recordValue(decision)) return null;
  switch (decision.type) {
    case 'apply': {
      if (editing) return null;
      const wire = lower(kind, decision.value, props.committed);
      return wire === null ? null : ['apply', props.bindingId, props.sequence, props.revision, kind, wire];
    }
    case 'preview':
      return editing ? previewCommand(props, kind, lower(kind, decision.value, props.committed)) : null;
    case 'begin':
      return keyboard && !event.repeat && !editing ? beginEdit(props) : null;
    case 'commit': case 'cancel':
      return keyboard && !event.repeat && editing ? finishEdit(props, decision.type) : null;
    default: return null;
  }
}

function focusedScalar(props, kind, decide) {
  return focusedEdit(props, kind, decide, scalarContext, scalarProposal);
}

function focusedComposite(props, kind, decide) {
  return focusedEdit(props, kind, decide, compositeContext, compositeProposal);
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
  defineComposite, defineColorChannel, defineGradientStopPosition, defineGradientStopColorChannel, defineColorListEntryChannel, defineCompositeActions, defineCompositeRows, defineCompositeVirtualRows, primaryIntent, applyCollectionIntent, applyComposite, previewComposite,
  dragScalar, dragComposite, focusedScalar, focusedComposite, commitEdit: props => finishEdit(props, 'commit'), cancelEdit: props => finishEdit(props, 'cancel') });
