/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../../ui.js';
import { collection } from '../../../collection.js';
import { select } from '../../../select.js';
import { navigationButton } from './navigation-presentation.js';
import { SpectrumFoundation } from './foundation.js';

/** The raw anchor key is still used by the dev host for exact focus/placement.
 * Share the detached state projection and guarded input presentation without
 * pretending this legacy single-root anchor is the split native editor. */
export function anchorSnapshot(props, selected, action) {
  const state = select.anchorState({ selected, open: props.open === undefined ? false : props.open,
    disabled: props.disabled === undefined ? false : props.disabled, readOnly: props.readOnly === undefined ? false : props.readOnly,
    reducedMotion: props.reducedMotion === undefined ? false : props.reducedMotion });
  if (action !== undefined && (typeof action !== 'string' || !action.trim())) {
    throw new TypeError('Select anchor requires a registered action reference.');
  }
  const blocked = state.blocked || action === undefined;
  return Object.freeze({ ...state, blocked, action: blocked ? null : action });
}

/** The host label can describe a key outside the projected options. No inferred
 * first selection, no sorting, no filtering and no cached option index. */
export function pickerText(items, selected, selectedText, placeholder) {
  if (selectedText !== undefined && typeof selectedText !== 'string') throw new TypeError('Invalid selected text.');
  if (items === undefined) items = [];
  if (!Array.isArray(items)) throw new TypeError('Picker items must be an array.');
  const seen = new Set();
  let found;
  for (const item of items) {
    if (!item || typeof item !== 'object' || Array.isArray(item) || !collection.isKey(item.id) || seen.has(item.id)) {
      throw new TypeError('Invalid or duplicate picker option key.');
    }
    seen.add(item.id);
    if (item.id === selected) found = item;
  }
  if (selected === null) return { text: placeholder, hasValue: false };
  return { text: selectedText ?? (found ? String(found.label ?? '') : String(selected)), hasValue: true };
}

export function anchorButton({ key, width, height, snapshot, children, textCursor = false }) {
  const node = navigationButton({ key, style: { width, height }, expanded: true,
    entry: { selected: snapshot.open, open: snapshot.open, blocked: snapshot.blocked, action: snapshot.action },
    reducedMotion: snapshot.reducedMotion, children });
  return textCursor ? ui.modify(node, n => ({ ...n, style: ui.style(n.style, { cursor: snapshot.blocked ? 'default' : 'text' }) })) : node;
}
