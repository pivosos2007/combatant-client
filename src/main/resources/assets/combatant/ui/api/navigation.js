/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { control } from './control.js';
import { choice } from './choice.js';
import { collection } from './collection.js';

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

/**
 * The header requests activation; only the authoritative open snapshot mounts content.
 * Disabling the header does not disable or remove an already open content subtree.
 */
function defineDisclosure(id, definition) {
  const { motions, presentHeader, presentContent } = definitionOf(id, definition,
    ['motions', 'presentHeader', 'presentContent']);
  if (typeof presentContent !== 'function') throw new TypeError('Disclosure requires a content presentation.');
  const Header = control.defineButton('@navigation:header:' + id, 'toggle', { motions, present: presentHeader });
  const content = collection.branch('@navigation:disclosure:' + id, { open: presentContent });
  return ui.component(id, { disabled: false, reducedMotion: false }, (props, scope) => {
    requireLazyContent(scope);
    const open = flag(props.open, 'Disclosure open');
    const disabled = flag(props.disabled, 'Disclosure disabled');
    const reducedMotion = flag(props.reducedMotion, 'Disclosure reducedMotion');
    const header = Header({ key: 'header', selected: open, onClick: props.onToggle,
      onSecondaryClick: props.onSecondaryClick, onAuxiliaryClick: props.onAuxiliaryClick,
      disabled, reducedMotion, disclosure: props });
    return ui.column({ key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children: [header, content('content', open ? 'open' : null, props)] });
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
  return ui.component(id, { disabled: false, reducedMotion: false }, (props, scope) => {
    requireLazyContent(scope);
    const strip = Strip({ key: 'strip', items: props.items, selected: props.selected,
      disabled: props.disabled, reducedMotion: props.reducedMotion,
      direction: leading ? 'column' : 'row', style: props.stripStyle });
    // The choice contract permits selected keys outside the visible collection.
    const children = [strip];
    const selected = props.selected;
    if (selected !== null) {
      for (const item of props.items) {
        if (item.id !== selected) continue;
        children.push(panels([item], props)[0]);
        break;
      }
    }
    return ui.node(leading ? 'row' : 'column', { key: scope.key, class: props.class, style: props.style,
      interactive: false, pointerEvents: 'none', children });
  });
}

export const navigation = Object.freeze({ defineDisclosure, defineTabs });
