/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../../ui.js';
import { control, guardOwnedButton } from '../../../control.js';
import { navigationShell } from './navigation-presentation.js';
import { actionGroup } from '../../../action-group.js';
import { placeOverlay } from '../../common/base.js';

/** The raw action keys remain stable for the current native gallery router.
 * Share policy and fixed placement while native wrapping/semantic focus ingress
 * are pending; no state or keyboard routing is retained here. */
export function renderGroup({ key, items, mode, selected, disabled, readOnly, width, height,
  minWidth, gap, rowGap, vertical, justified, connected, radius, border, frameName, widthOf, render }) {
  const entries = actionGroup.project(items, { selectionMode: mode, selectedKeys: selected, disabled, readOnly });
  for (const entry of entries) {
    if (typeof entry.key !== 'string') throw new TypeError('Spectrum action IDs must be stable strings.');
  }
  const layout = actionGroup.fixedRows(entries, { width, height, minWidth, gap, rowGap, vertical, justified }, widthOf);
  const children = [], decorations = [];
  const round = ui.corner.rounded(radius), square = ui.corner.square();
  const frame = (suffix, x, y, w, h) => control.decoration(ui.shape({ key: key + ':' + frameName + suffix,
    shape: 'box', style: ui.absolute(x, y, w, h), corners: ui.corner.all(round),
    fill: '#00000000', stroke: border, strokeWidth: 1, interactive: false }));
  if (connected && vertical && layout.rows.length) decorations.push(frame('', 0, 0, layout.width, layout.height));
  for (const [ri, row] of layout.rows.entries()) {
    if (connected && !vertical) decorations.push(frame(':' + ri, 0, row.y, row.width, height));
    for (const [ci, cell] of row.items.entries()) {
      const { entry, x, width: w } = cell;
      const first = vertical ? ri === 0 : ci === 0;
      const last = vertical ? ri === layout.rows.length - 1 : ci === row.items.length - 1;
      const corners = !connected ? undefined : vertical
        ? ui.corner.mixed(first ? round : square, first ? round : square, last ? round : square, last ? round : square)
        : ui.corner.mixed(first ? round : square, last ? round : square, last ? round : square, first ? round : square);
      const node = render(entry.item, { key: key + ':item:' + entry.key, width: w, corners,
        disabled: entry.blocked, selected: entry.selected, onClick: entry.action ?? undefined });
      // The legacy skins emit native buttons. Keep their identities and action
      // refs, but explicitly fence disabled input and make decorations passive.
      children.push(guardOwnedButton({ ...placeOverlay(node, x, row.y, w, height),
        props: { ...node.props, disabled: entry.blocked, interactive: true },
        children: node.children.map(control.decoration) }));
      if (connected && !first) decorations.push(control.decoration(ui.shape({
        key: key + ':separator:' + entry.key, shape: 'rect', interactive: false, fill: border,
        style: vertical ? ui.absolute(1, row.y, layout.width - 2, 1) : ui.absolute(x, row.y + 1, 1, height - 2) })));
    }
  }
  return navigationShell(ui.stack({ key, style: { width: layout.width, height: layout.height },
    interactive: false, pointerEvents: 'none', children: [...children, ...decorations] }), children, decorations);
}
