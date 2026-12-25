/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';
import { ui } from '../../../ui.js';
import { control, guardOwnedButton } from '../../../control.js';
import { navigationShell } from './navigation-presentation.js';
import { interaction } from '../../../interaction.js';
import { collectionActions } from '../../../collection-actions.js';
import { SpectrumFoundation } from './foundation.js';

const motion = interaction.motionProfile({ motions: {
  hover: { durationMs: 120, easing: 'ease-out-cubic' },
  focusVisible: { durationMs: 110, easing: 'ease-out-cubic' },
}, signals: ['disabled', 'selected'] });

function focusRing(key, width, height, palette, blocked) {
  return control.decoration(SpectrumFoundation.rect(key, 0, 0, width, height, 6,
    '#00000000', palette.focus, 2, { stateSource: 'parent', strokeReactive: {
      base: palette.focus, alphaBase: 0, alphaTerms: blocked ? {} : { focusVisible: 1 },
    } }));
}

function tag(key, row, x, y, w, h, label, size, p, emphasized, reducedMotion) {
  const { selected, selectable, removable, blocked, disabled, selectionAction, removalAction } = row;
  const color = disabled ? p.disabled : selected && emphasized ? p.onAccent : p.text;
  const fill = disabled ? p.disabledSurface : selected ? (emphasized ? p.accent : p.selected) : p.raised;
  const tkey = `${key}:item:${row.key}`, rk = `${key}:remove:${row.key}`;
  const primaryWidth = w - (removable ? 23 : 0);
  const actions = [], decorations = [];
  const children = [control.decoration(SpectrumFoundation.rect(`${tkey}:surface`, 0, 0, w, h, 6,
    fill, selected ? p.accent : p.border, 1))];
  decorations.push(children[0]);
  const text = control.decoration(SpectrumFoundation.text(`${tkey}:label`, label, 8, 0,
    Math.max(1, primaryWidth - 16), h, { size: size === 'S' ? 13 : 14, color, align: 'center' }));
  if (selectable) {
    const select = guardOwnedButton(ui.modify(ui.button({ key: tkey, style: ui.absolute(0, 0, primaryWidth, h, { cursor: SpectrumFoundation.cursor(blocked) }),
      disabled: blocked, interactive: true,
      stateValues: { selected, disabled: blocked },
      ...(selectionAction === null ? {} : { onClick: selectionAction }),
      children: [text, focusRing(`${tkey}:focus`, primaryWidth, h, p, blocked)] }), motion(reducedMotion)));
    actions.push(select); children.push(select);
  } else {
    const labelNode = control.decoration(ui.stack({ key: tkey, style: ui.absolute(0, 0, primaryWidth, h),
      interactive: false, children: [text] }));
    decorations.push(labelNode); children.push(labelNode);
  }
  if (removable) {
    const remove = guardOwnedButton(ui.modify(ui.button({ key: rk, style: ui.absolute(primaryWidth, 0, 23, h, { cursor: SpectrumFoundation.cursor(blocked) }),
      disabled: blocked, interactive: true,
      stateValues: { disabled: blocked }, ...(removalAction === null ? {} : { onClick: removalAction }),
      children: [control.decoration(ui.svg({ key: `${rk}:icon`, asset: 'x', tint: color,
        interactive: false, style: ui.absolute(5, (h - 13) / 2, 13, 13) })),
        focusRing(`${rk}:focus`, 23, h, p, blocked)] }), motion(reducedMotion)));
    actions.push(remove); children.push(remove);
  }
  return navigationShell(ui.stack({ key: `${key}:entry:${row.key}`, style: ui.absolute(x, y, w, h),
    interactive: false, pointerEvents: 'none', children }), actions, decorations);
}

export class SpectrumTagGroup extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:tag-group'), p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(96, ui.num(props.width, 430));
    const size = ui.str(props.size, 'M').toUpperCase();
    const h = ({ S: 25, M: 29, L: 34 })[size] || 29, gap = 7;
    const maxRows = Math.max(1, Math.floor(ui.num(props.maxRows, 100)));
    const rows = collectionActions.project(props.items === undefined ? [] : props.items, {
      selectionMode: props.selectionMode, selectedKeys: props.selectedIds,
      disabled: props.disabled, readOnly: props.readOnly,
    });
    // The existing native lab uses the raw string key of each action root.
    for (const row of rows) {
      if (typeof row.key !== 'string') throw new TypeError('Spectrum tag IDs must be stable strings.');
    }
    const reducedMotion = props.reducedMotion === undefined ? false : props.reducedMotion;
    if (typeof reducedMotion !== 'boolean') throw new TypeError('Tag reducedMotion must be boolean.');
    const children = [control.decoration(SpectrumFoundation.text(`${key}:label`, ui.str(props.label, 'Tags'),
      0, 0, width, 30, { size: 17, strong: true }))];
    const entries = [], decorations = [children[0]];
    let x = 0, y = 42, line = 1, remaining = 0;
    for (let i = 0; i < rows.length; i++) {
      const row = rows[i], label = ui.str(row.item.label, row.key);
      const w = Math.min(width, Math.max(50, label.length * 7.6 + 21 + (row.removable ? 24 : 0)));
      if (x > 0 && x + w > width) { x = 0; y += h + gap; line++; }
      if (line > maxRows) { remaining = rows.length - i; y -= h + gap; break; }
      const entry = tag(key, row, x, y, w, h, label, size, p, !!props.emphasized, reducedMotion);
      entries.push(entry); children.push(entry);
      x += w + gap;
    }
    if (remaining) {
      const overflow = control.decoration(SpectrumFoundation.text(`${key}:overflow`,
        `+${remaining} more`, 0, y + h + 6, width, 23, { size: 14, color: p.muted }));
      decorations.push(overflow); children.push(overflow);
    }
    const total = y + h + (remaining ? 30 : 0) + 12;
    if (props.description) {
      const description = control.decoration(SpectrumFoundation.text(`${key}:description`, props.description,
        0, total, width, 26, { size: 14, color: p.muted }));
      decorations.push(description); children.push(description);
    }
    return navigationShell(ui.stack({ key, style: ui.absolute(0, 0, width, total + (props.description ? 30 : 0)),
      interactive: false, pointerEvents: 'none', children }), entries, decorations);
  }
}
