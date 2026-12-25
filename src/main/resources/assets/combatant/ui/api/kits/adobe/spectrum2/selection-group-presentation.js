/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { layout } from '../../../layout.js';
import { actionGroup } from '../../../action-group.js';
import { SpectrumFoundation } from './foundation.js';
import { cellNode } from '../../common/base.js';

/** Same detached selection/admission policy as the action groups. Raw string
 * keys are required here by the existing Spectrum Java keyboard router. */
export function choices(props, mode, selectedKeys) {
  const entries = actionGroup.project(props.items === undefined ? [] : props.items, {
    selectionMode: mode, selectedKeys, disabled: !!props.disabled, readOnly: !!props.readOnly,
  });
  for (const entry of entries) {
    if (typeof entry.key !== 'string') throw new TypeError('Spectrum choice IDs must be stable strings.');
  }
  return entries;
}

/** Fixed track count from a supplied allocation; native grid performs assignment.
 * The common grid currently has a single gap, so independent gaps use spacer
 * tracks. There are no per-option authored absolute positions. */
export function choiceTracks(count, width, cellHeight, minWidth, horizontal, gapX = 0, gapY = 0, fixedColumns) {
  const columns = fixedColumns ?? (horizontal ? Math.max(1, Math.min(count || 1,
    Math.floor((width + gapX) / (minWidth + gapX)))) : 1);
  const rows = Math.ceil(count / columns);
  return { columns, rows, width, cellHeight, gapX, gapY,
    cellWidth: (width - gapX * (columns - 1)) / columns,
    height: rows * cellHeight + Math.max(0, rows - 1) * gapY };
}

function tracks(count, value, gap) {
  const result = [];
  for (let i = 0; i < count; i++) {
    if (i && gap > 0) result.push(gap);
    result.push(value);
  }
  return result;
}

export function choiceGrid(key, entries, frame, x, y, render) {
  if (!entries.length) return undefined;
  const { columns, rows, width, height, cellWidth, cellHeight, gapX, gapY } = frame;
  const children = entries.map((entry, i) => {
    const view = { key: `${key}:item:${entry.key}`, width: cellWidth, selected: entry.selected,
      disabled: entry.blocked, onClick: entry.action ?? undefined };
    const node = render(entry.item, view);
    // Replace legacy absolute placement, not the native activation root or its key.
    const placed = cellNode(node, { gridRow: Math.floor(i / columns) * (gapY > 0 ? 2 : 1),
      gridColumn: (i % columns) * (gapX > 0 ? 2 : 1),
      ...(cellWidth < 32 ? { clip: true, overflow: 'hidden' } : {}),
      cursor: SpectrumFoundation.cursor(entry.blocked) });
    return { ...placed,
      props: { ...placed.props, interactive: true, disabled: entry.blocked },
      children: placed.children.map(control.decoration) };
  });
  return ui.modify(ui.panel({ key: `${key}:choices`, style: ui.absolute(x, y, width, height),
    interactive: false, pointerEvents: 'none', children }), layout.grid({
    columns: tracks(columns, layout.track.fr(1), gapX), rows: tracks(rows, cellHeight, gapY), gap: 0,
  }));
}

export function fieldSurface({ key, width, height, label, labelHeight, palette, disabled, invalid,
  grid, help, helpY, helpHeight = 26 }) {
  const children = [control.decoration(SpectrumFoundation.text(`${key}:label`, label, 0, 0, width,
    labelHeight, { size: 17, strong: true, color: disabled ? palette.disabled : palette.text }))];
  if (grid !== undefined) children.push(grid);
  if (help) children.push(control.decoration(SpectrumFoundation.text(`${key}:help`, help, 0, helpY, width,
    helpHeight, { size: 14, color: disabled ? palette.disabled : invalid ? palette.danger : palette.muted,
      wrap: true, maxLines: 2 })));
  return ui.stack({ key, style: { width, height }, interactive: false, pointerEvents: 'none', children });
}
