/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { actionGroup } from './action-group.js';

function flag(value, name) {
  if (typeof value !== 'boolean') throw new TypeError(name + ' must be boolean.');
  return value;
}

function optionsOf(options, fields) {
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Navigation options must be a plain object.');
  }
  for (const key of Reflect.ownKeys(options)) {
    if (!fields.includes(key)) throw new TypeError('Unknown navigation option.');
  }
  return options;
}

/** A complete supplied hierarchy, not a router or an off-window virtual index.
 * Validate hidden branches as well as visible rows. Selection/expansion remains
 * the owner's snapshot; disabled parents do not implicitly lock descendants. */
function hierarchy(items, options = {}) {
  const { selected = null, disabled = false, readOnly = false } = optionsOf(options, ['selected', 'disabled', 'readOnly']);
  const flat = [], states = [], seen = new Set();
  function visit(branch, depth, visible) {
    if (!Array.isArray(branch)) throw new TypeError('Navigation branch must be an array.');
    for (const item of branch) {
      if (depth >= 256) throw new RangeError('Navigation depth exceeds 256 levels.');
      if (!item || typeof item !== 'object' || Array.isArray(item) || seen.has(item)) {
        throw new TypeError('Invalid or repeated navigation item.');
      }
      seen.add(item);
      const heading = item.type === 'header';
      if (heading && item.onClick !== undefined) throw new TypeError('Navigation headings are passive.');
      const children = item.children === undefined ? [] : item.children;
      if (!Array.isArray(children)) throw new TypeError('Navigation children must be an array.');
      const expanded = item.expanded === undefined ? false : flag(item.expanded, 'Navigation expanded');
      const expandable = !heading && children.length > 0;
      const open = expandable && expanded;
      flat.push(item);
      states.push({ heading, depth, expandable, open, visible });
      if (children.length) visit(children, depth + 1, visible && (heading || open));
    }
  }
  visit(items, 0, true);
  const entries = actionGroup.project(flat, { selectionMode: 'single', selectedKeys: selected === null ? [] : [selected],
    disabled, readOnly });
  return Object.freeze(entries.map((entry, i) => Object.freeze({ ...entry, ...states[i],
    selected: !states[i].heading && entry.selected })));
}

function dimension(value, name) {
  if (typeof value !== 'number' || !Number.isFinite(Math.fround(value)) || Math.fround(value) <= 0) {
    throw new TypeError('Invalid navigation ' + name + '.');
  }
  return value;
}

/** Project ancestry and a bounded allocation for the existing fixed-width
 * breadcrumb presentation. measure() supplies preferred extents, not a second
 * text renderer. The collapse rule deliberately matches the current Java lab
 * overflow partition; a future measured owner should supply that partition. */
function path(items, options = {}) {
  const { width: authoredWidth, measure, forceCollapse = false, allowCollapse = true,
    disabled = false, readOnly = false } = optionsOf(options,
    ['width', 'measure', 'forceCollapse', 'allowCollapse', 'disabled', 'readOnly']);
  const width = dimension(authoredWidth, 'width');
  if (typeof measure !== 'function') throw new TypeError('Navigation path requires preferred widths.');
  flag(forceCollapse, 'forceCollapse');
  flag(allowCollapse, 'allowCollapse');
  const entries = actionGroup.project(items, { disabled, readOnly });
  const routes = entries.map((entry, index) => Object.freeze({ kind: 'route', index,
    entry, current: index === entries.length - 1, preferredWidth: dimension(measure(entry.item), 'preferred width') }));
  const full = routes.reduce((sum, route) => sum + route.preferredWidth + 20, 0);
  let visible = routes, hidden = [];
  if (allowCollapse && routes.length > 3 && (forceCollapse || full > width)) {
    let keep = routes.length - 1;
    let budget = routes[0].preferredWidth + routes[keep].preferredWidth + 68;
    while (keep > 2 && budget + routes[keep - 1].preferredWidth + 20 < width) {
      keep--;
      budget += routes[keep].preferredWidth + 20;
    }
    hidden = routes.slice(1, keep);
    visible = [routes[0], { kind: 'overflow', preferredWidth: 38 }, ...routes.slice(keep)];
  }
  const separators = Math.max(0, visible.length - 1);
  const separatorWidth = separators ? Math.min(19, width / (2 * separators)) : 0;
  const available = width - separatorWidth * separators;
  const preferred = visible.reduce((sum, route) => sum + route.preferredWidth, 0);
  const scale = preferred > available ? available / preferred : 1;
  // Fit the complete row before native flow; never manufacture a one-pixel
  // hit region outside its allocation. Leave unused width when the path fits.
  const allocated = visible.map(route => Object.freeze({ ...route,
    width: dimension(route.preferredWidth * scale, 'allocated width') }));
  return Object.freeze({ visible: Object.freeze(allocated), hidden: Object.freeze(hidden), separatorWidth });
}

export const navigationRoute = Object.freeze({ hierarchy, path });
