/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../../ui.js';
import { actionGroup } from '../../../action-group.js';
import { layout } from '../../../layout.js';
import { navigationShell } from './navigation-presentation.js';

/** Compatibility raw keys are unique across the full source, including hidden
 * tree items. The colon is reserved by the existing Java action/key router unless
 * a consumer opts into raw context keys explicitly. */
export function requireViewKeys(entries, allowReservedKeys = false) {
  for (const entry of entries) {
    if (typeof entry.key !== 'string' || (!allowReservedKeys && entry.key.includes(':'))) {
      throw new TypeError('Spectrum collection view IDs must be stable strings without colon.');
    }
  }
  return entries;
}

export function viewEntries(props, mode) {
  const entries = requireViewKeys(actionGroup.project(props.items === undefined ? [] : props.items, {
    selectionMode: mode, selectedKeys: mode === 'none' ? [] : props.selectedIds,
    disabled: !!props.disabled, readOnly: !!props.readOnly,
  }), props.allowReservedKeys === true);
  // These existing views treat selectionMode=none as display-only; it is not
  // a hidden activation route. Keep the native key/type but fence admission.
  return mode === 'none' ? entries.map(entry => ({ ...entry, blocked: true, action: null })) : entries;
}

/** Fixed column allocation for eager rows. Native flow owns placement. */
export function viewColumn({ key, width, height, x = 0, y = 0, children }) {
  return ui.column({ key, style: ui.absolute(x, y, width, height, { gap: 0, alignItems: 'start' }),
    interactive: false, pointerEvents: 'none', children });
}

/** Native equal-width grid; the caller provides fixed presentation dimensions. */
export function viewGrid({ key, width, height, columns, rows, cardHeight, gap, children }) {
  if (!children.length) return undefined;
  return ui.modify(ui.panel({ key, style: { width, height }, interactive: false, pointerEvents: 'none', children }),
    layout.grid({ columns: Array(columns).fill(layout.track.fr(1)), rows: Array(rows).fill(cardHeight), gap }));
}

/** Outer placement shell keeps the catalog's raw root key and protects every
 * owned action, passive decoration, and native placement container. */
export function viewSurface({ key, width, height, children, actions, decorations = [], shells = [] }) {
  return navigationShell(ui.stack({ key, style: { width, height }, interactive: false,
    pointerEvents: 'none', children }), actions, decorations, shells);
}
