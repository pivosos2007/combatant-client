/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, revalidateOwnedComponent, validateOwnedDecoration } from './control.js';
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
  for (const child of node.children) revalidateOwnedComponent(child);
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

/**
 * Eager, controlled accordion. Each item retains its own disclosure identity.
 * Closed branches are not mounted; header policy never locks open content.
 */
function defineAccordion(id, definition) {
  const { mode = 'multiple', motions, presentHeader, presentContent } = definitionOf(id, definition,
    ['mode', 'motions', 'presentHeader', 'presentContent']);
  if (mode !== 'single' && mode !== 'multiple') throw new TypeError('Unknown accordion mode.');
  if (typeof presentHeader !== 'function' || typeof presentContent !== 'function') {
    throw new TypeError('Accordion requires header and content presentations.');
  }
  const Disclosure = defineDisclosure('@navigation:accordion:' + id, {
    motions,
    presentHeader: ({ disclosure }, scope) => presentHeader(disclosure.entry, scope),
    presentContent: ({ entry }) => presentContent(entry),
  });
  const render = collection.keyed('@navigation:sections:' + id, row => row.entry.key,
    ({ entry, onClick, onSecondaryClick, onAuxiliaryClick }, _key, reducedMotion) =>
      Disclosure({ entry, open: entry.open, onToggle: onClick, onSecondaryClick, onAuxiliaryClick,
        disabled: entry.disabled, readOnly: entry.readOnly, reducedMotion }));
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false }, (props, scope) => {
    requireLazyContent(scope);
    const reducedMotion = flag(props.reducedMotion, 'Accordion reducedMotion');
    const entries = projectExpansion(props.items, { mode, disabled: props.disabled, readOnly: props.readOnly });
    // Validate all action references before invoking a kit, including a closed or blocked item.
    const rows = entries.map(entry => {
      const { onClick, onSecondaryClick, onAuxiliaryClick } = entry.item;
      requireAction(onClick, 'Accordion action');
      if (onSecondaryClick !== undefined) requireAction(onSecondaryClick, 'Accordion secondary action');
      if (onAuxiliaryClick !== undefined) requireAction(onAuxiliaryClick, 'Accordion auxiliary action');
      return { entry, onClick, onSecondaryClick, onAuxiliaryClick };
    });
    const children = render(rows, reducedMotion);
    return guardedNavigation(ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children }), children);
  });
}

function requireAction(value, name) {
  if (typeof value !== 'string' || !value.trim()) throw new TypeError(name + ' requires an action reference.');
}

// A current destination is displayed but cannot request navigation to itself.
// Capture the action/policy envelope before presentations run; custom payloads stay borrowed.
function link(item, kind, current, boundary = false) {
  if (!item || typeof item !== 'object' || Array.isArray(item)) throw new TypeError('Invalid navigation item.');
  const { id, disabled, readOnly, onClick } = item;
  return { id, kind, item, disabled, onClick,
    readOnly: (readOnly === undefined ? false : flag(readOnly, 'Navigation item readOnly')) ||
      current === id || boundary };
}

/** One native action root per actionable entry; missing references produce passive
 * decoration, never a placeholder action. The existing group projector owns policy. */
function defineStrip(id, definition, mode) {
  const { motions, present } = definitionOf(id, definition, ['motions', 'present']);
  if (typeof present !== 'function') throw new TypeError('Navigation strip requires a presentation.');
  const Button = control.defineButton('@navigation:link:' + id, 'toggle', {
    motions, present: ({ entry }) => present(entry),
  });
  const render = collection.keyed('@navigation:links:' + id, row => row.entry.key,
    ({ entry, reference }, _key, reducedMotion) => {
      if (reference !== undefined) {
        return Button({ entry, selected: entry.selected, disabled: entry.blocked,
          onClick: reference, reducedMotion });
      }
      const view = definitionOf(id, present(entry), ['style', 'class', 'children']);
      const passive = control.decoration(ui.panel({ class: view.class, style: view.style, children: view.children }));
      return guardComponentRoot(passive, validateOwnedDecoration, undefined);
    });
  return ui.component(id, { disabled: false, readOnly: false, reducedMotion: false, direction: 'row' }, (props, scope) => {
    requireLazyContent(scope);
    const reducedMotion = flag(props.reducedMotion, 'Navigation reducedMotion');
    const direction = props.direction;
    if (direction !== 'row' && direction !== 'column') throw new TypeError('Invalid navigation direction.');
    const { items, current } = mode === 'pagination' ? pageLinks(props) : trailLinks(props, mode);
    const rows = actionGroup.project(items, {
      selectionMode: 'single', selectedKeys: current === null ? [] : [current],
      disabled: props.disabled, readOnly: props.readOnly,
    }).map(({ item: envelope, ...entry }) => ({
      entry: Object.freeze({ ...entry, item: envelope.item, kind: envelope.kind }),
      reference: envelope.onClick,
    }));
    const children = render(rows, reducedMotion);
    return guardedNavigation(ui.node(direction, { key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children }), children);
  });
}

function trailLinks(props, mode) {
  const { items } = props;
  if (!Array.isArray(items)) throw new TypeError('Navigation items must be an array.');
  const breadcrumb = mode === 'breadcrumbs';
  const current = breadcrumb ? (items.length ? items[items.length - 1]?.id : null) : props.current;
  if (current !== null && !collection.isKey(current)) throw new TypeError('Invalid current navigation key.');
  const links = new Array(items.length);
  for (let i = 0; i < links.length; i++) links[i] = link(items[i], 'item', current);
  if (current !== null && !links.some(item => item.id === current)) {
    throw new TypeError('Current navigation key is not in the supplied trail.');
  }
  return { items: links, current };
}

function pageLinks({ pages, current, pageCount, onPrevious, onNext }) {
  if (!Number.isSafeInteger(pageCount) || pageCount < 0 ||
      (pageCount === 0 ? current !== null : !Number.isSafeInteger(current) || current < 1 || current > pageCount)) {
    throw new TypeError('Invalid pagination snapshot.');
  }
  if (!Array.isArray(pages)) throw new TypeError('Pagination pages must be an array.');
  const previous = Object.freeze({ id: 'previous', onClick: onPrevious });
  const next = Object.freeze({ id: 'next', onClick: onNext });
  let last = 0, found = false;
  const items = [link(previous, 'previous', current, current === null || current === 1)];
  for (let i = 0; i < pages.length; i++) {
    const row = link(pages[i], 'page', current);
    if (!Number.isSafeInteger(row.id) || row.id <= last || row.id > pageCount) {
      throw new TypeError('Page keys must be ascending one-based integers within the page count.');
    }
    last = row.id;
    found ||= last === current;
    items.push(row);
  }
  if (current !== null && !found) throw new TypeError('Current page must be in the supplied page window.');
  items.push(link(next, 'next', current, current === null || current === pageCount));
  return { items, current };
}

export const navigation = Object.freeze({ defineDisclosure, defineTabs, projectExpansion, defineAccordion,
  defineBreadcrumbs: (id, definition) => defineStrip(id, definition, 'breadcrumbs'),
  defineSteps: (id, definition) => defineStrip(id, definition, 'steps'),
  definePagination: (id, definition) => defineStrip(id, definition, 'pagination'),
});
