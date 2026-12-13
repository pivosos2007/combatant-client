/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, validateOwnedDecoration } from './control.js';
import { collection } from './collection.js';

function length(value, name, positive = false) {
  const n = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(n) || value < 0 || (positive && n <= 0)) {
    throw new TypeError(`Invalid avatar ${name}.`);
  }
  return n || 0;
}

function keyOfRoot(key) {
  if (typeof key !== 'string' || !key.trim()) throw new TypeError('Avatar requires a stable root key.');
  return key;
}

function passive(node) {
  const result = control.decoration(node);
  return guardComponentRoot(result, validateOwnedDecoration, undefined);
}

/** Fixed square presentation, not an asset resolver or an input owner. */
function surface({ key, size, background, content, overlay }) {
  size = length(size, 'size', true);
  return passive(ui.stack({ key: keyOfRoot(key), style: { width: size, height: size },
    interactive: false, pointerEvents: 'none', children: [background, content, overlay] }));
}

/** Native row overlap with stable member identities; no stored item order or JS geometry solver. */
function defineGroup(id, { renderMember, renderOverflow }) {
  if (typeof renderMember !== 'function' || typeof renderOverflow !== 'function') {
    throw new TypeError('Avatar group requires member and overflow renderers.');
  }
  const Members = collection.keyed(id, item => item.id, (item, key, ctx) => {
    return ui.stack({ style: { width: ctx.size, height: ctx.size, flexShrink: 0,
      marginLeft: key === ctx.first ? 0 : -ctx.overlap }, interactive: false,
      pointerEvents: 'none', children: renderMember(item, key, ctx.size, ctx.context) });
  });
  return function group({ key, items, size, overlap = 0, maxVisible = 5, context, label }) {
    keyOfRoot(key);
    size = length(size, 'size', true);
    overlap = length(overlap, 'overlap');
    if (overlap >= size) throw new RangeError('Avatar overlap must be smaller than size.');
    if (!Number.isSafeInteger(maxVisible) || maxVisible < 0) throw new TypeError('Invalid avatar visible limit.');
    if (!Array.isArray(items)) throw new TypeError('Avatar group items must be an array.');
    const seen = new Set();
    // Validate hidden members too: overflow never masks a broken identity snapshot.
    for (const item of items) {
      if (!item || typeof item !== 'object' || Array.isArray(item) || !collection.isKey(item.id) || seen.has(item.id)) {
        throw new TypeError('Invalid or duplicate avatar member key.');
      }
      seen.add(item.id);
    }
    const visible = items.slice(0, maxVisible);
    const children = Members(visible, { size, overlap, first: visible[0]?.id, context });
    const hidden = items.length - visible.length;
    if (hidden) children.push(ui.stack({ key: 'overflow', style: { width: size, height: size,
      flexShrink: 0, marginLeft: visible.length ? 5 : 0 }, interactive: false,
      pointerEvents: 'none', children: renderOverflow(hidden, size, context) }));
    if (label != null) children.push(ui.stack({ key: 'label', style: { height: size,
      marginLeft: children.length ? 12 : 0 }, interactive: false, pointerEvents: 'none', children: label }));
    const row = ui.row({ key: 'members', style: { width: 'fit', height: size, alignItems: 'center' },
      interactive: false, pointerEvents: 'none', children });
    // Keep an outer placement root: callers may assign it a frame without replacing flow style.
    return passive(ui.stack({ key, style: { width: 'fit', height: size }, interactive: false,
      pointerEvents: 'none', children: [row] }));
  };
}

export const avatar = Object.freeze({ surface, defineGroup });
