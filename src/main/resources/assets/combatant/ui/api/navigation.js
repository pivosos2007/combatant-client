/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent } from './control.js';
import { choice } from './choice.js';
import { collection } from './collection.js';
import { actionGroup } from './action-group.js';

function definitionOf(id, definition, fields) {
  if (typeof id !== 'string' || !id.trim()) throw new TypeError('Navigation ID must be nonblank.');
  if (!definition || typeof definition !== 'object' || Array.isArray(definition)) {
    throw new TypeError('Navigation definition must be an object.');
  }
  for (const key of Object.keys(definition)) {
    if (!fields.includes(key)) throw new TypeError(`Unknown navigation definition field: ${key}`);
  }
  return definition;
}

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(`${name} must be boolean.`);
  return value;
}

function requireLazyContent(scope) {
  if (scope.children.length || Object.keys(scope.slots).length) {
    throw new TypeError('Navigation content must come from its lazy presentation callback.');
  }
}

// Navigation modifiers can style the shell, not replace the authored activation
// owner or mount different content. Content itself is an independent subtree.
function guardNavigationShell(node, expected) {
  validateOwnedShell(node, expected);
  // Header or Choice strip owns its activation. Choice in turn validates its
  // options. The open content/panel keeps an independent input contract.
  revalidateOwnedComponent(node.children[0]);
  if (node.children.length === 2) revalidateOwnedComponent(node.children[1]);
}

function guardedNavigation(root, children) {
  return guardComponentRoot(root, guardNavigationShell, captureOwnedChildren(children));
}

/**
 * The header requests activation; only the authoritative open snapshot mounts content.
 * Disabling or locking the header does not disable or remove an already open content subtree.
 */
function defineDisclosure(id, definition) {
  const { motions, presentHeader, presentContent } = definitionOf(id, definition,
    ['motions', 'presentHeader', 'presentContent']);
  if (typeof presentContent !== 'function') throw new TypeError('Disclosure requires a content presentation.');
  const Header = control.defineButton('@navigation:header:' + id, 'toggle', { motions, present: presentHeader });
  const content = collection.branch('@navigation:disclosure:' + id, { open: presentContent });
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    requireLazyContent(scope);
    const open = flag(props.open, 'Disclosure open');
    const disabled = flag(props.disabled, 'Disclosure disabled');
    const readOnly = flag(props.readOnly, 'Disclosure readOnly');
    const reducedMotion = flag(props.reducedMotion, 'Disclosure reducedMotion');
    Object.freeze(props);
    const header = Header({ key: 'header', selected: open, onClick: props.onToggle,
      onSecondaryClick: props.onSecondaryClick, onAuxiliaryClick: props.onAuxiliaryClick,
      disabled: disabled || readOnly, reducedMotion, disclosure: props });
    const children = [header];
    if (open) children.push(content('content', 'open', props));
    const root = ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children });
    return guardedNavigation(root, children);
  });
}

/**
 * Only a selected item present in the current snapshot mounts a panel.
 * Tab keys and panel keys use the same data identity rules as keyed collections.
 * The arrangement is fixed per definition; no selection or history is stored here.
 */
function defineTabs(id, definition) {
  const { arrangement = 'top', motions, presentTab, presentPanel } = definitionOf(id, definition,
    ['arrangement', 'motions', 'presentTab', 'presentPanel']);
  if (arrangement !== 'top' && arrangement !== 'leading') throw new TypeError('Unknown tab arrangement.');
  if (typeof presentPanel !== 'function') throw new TypeError('Tabs require a panel presentation.');
  const leading = arrangement === 'leading';
  const Strip = choice.define('@navigation:strip:' + id, 'single', { motions, present: presentTab });
  const panels = collection.keyed('@navigation:panel:' + id, item => item.id,
    (item, _key, snapshot) => presentPanel(item, snapshot));
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    requireLazyContent(scope);
    const { items, selected, disabled, readOnly, reducedMotion } = props;
    Object.freeze(props);
    const strip = Strip({ key: 'strip', items, selected,
      disabled, readOnly, reducedMotion,
      direction: leading ? 'column' : 'row', style: props.stripStyle });
    // The choice contract permits selected keys outside the visible collection.
    const children = [strip];
    if (selected !== null) {
      for (const item of items) {
        if (item.id !== selected) continue;
        children.push(panels([item], props)[0]);
        break;
      }
    }
    const root = ui.node(leading ? 'row' : 'column', { key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children });
    return guardedNavigation(root, children);
  });
}

/**
 * Read-side expansion for retained header/content presentations. Expansion is
 * the committed owner snapshot; progress is an optional owner-sampled visual
 * fraction, not an instruction to mount input or advance a clock.
 * Single mode constrains expanded keys, not overlapping transition samples.
 */
function projectExpansion(items, options = {}) {
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Expansion options must be a plain object.');
  }
  for (const key of Reflect.ownKeys(options)) {
    if (key !== 'mode' && key !== 'disabled' && key !== 'readOnly') throw new TypeError('Unknown expansion option.');
  }
  const { mode = 'multiple', disabled = false, readOnly = false } = options;
  if (!Array.isArray(items)) throw new TypeError('Expansion items must be an array.');
  if (mode !== 'single' && mode !== 'multiple') throw new TypeError('Unknown expansion mode.');
  const selectedKeys = [];
  const samples = new Array(items.length);
  for (let i = 0; i < items.length; i++) {
    const item = items[i];
    if (!item || typeof item !== 'object' || Array.isArray(item)) throw new TypeError('Invalid expansion item.');
    const open = flag(item.expanded === undefined ? false : item.expanded, 'Expansion expanded');
    const progress = item.progress === undefined ? Number(open) : item.progress;
    if (typeof progress !== 'number' || !Number.isFinite(progress) || progress < 0 || progress > 1) {
      throw new TypeError('Expansion progress must be a normalized owner sample.');
    }
    if (open) selectedKeys.push(item.id);
    samples[i] = progress || 0;
  }
  const rows = actionGroup.project(items, { selectionMode: mode, selectedKeys, disabled, readOnly });
  return Object.freeze(rows.map((row, i) => Object.freeze({ ...row, open: row.selected, progress: samples[i] })));
}

export const navigation = Object.freeze({ defineDisclosure, defineTabs, projectExpansion });
