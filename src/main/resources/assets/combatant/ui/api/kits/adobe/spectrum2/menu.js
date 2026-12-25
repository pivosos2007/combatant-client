/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractOverlayComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { control } from '../../../control.js';
import { menu } from '../../../menu.js';
import { SpectrumFoundation } from './foundation.js';
import { navigationButton, navigationShell } from './navigation-presentation.js';

const rowHeight = kind => kind === 'separator' ? 13 : kind === 'header' ? 30 : 42;
function plan(props) {
  const width = Math.max(190, ui.num(props.width, 264));
  const items = props.items === undefined ? [] : props.items;
  // The old dev host publishes an index into the unfiltered snapshot. Convert
  // it once at this boundary; selection and real focus remain native-owned.
  const index = ui.num(props.focusIndex, -1);
  const focusKey = props.focusKey !== undefined ? props.focusKey :
    (Array.isArray(items) && Number.isInteger(index) ? items[index]?.id ?? null : null);
  const rows = menu.project(items, { selectionMode: props.selectionMode, selectedKeys: props.selectedIds,
    disabled: props.disabled, readOnly: props.readOnly, focusKey });
  for (const row of rows) if (typeof row.key !== 'string') throw new TypeError('Spectrum menu IDs must be stable strings.');
  return { width, rows, height: 16 + rows.reduce((sum, row) => sum + rowHeight(row.kind), 0) };
}

export class SpectrumMenu extends AbstractOverlayComponent {
  static height(props = {}) { return plan(props).height; }

  /** Detached rectangular-anchor policy, not a request to open a portal. */
  static opening(props = {}, options = {}) {
    const { width, height } = plan(props);
    return menu.opening(width, height, options);
  }

  static render(props = {}) {
    const key = ui.str(props.key, 's2:menu'), p = SpectrumFoundation.colors(props.colors);
    const { width: w, rows, height } = plan(props), inner = w - 16;
    const surface = control.decoration(SpectrumFoundation.rect(`${key}:surface`, 0, 0, w, height, 12, p.raised, p.border, 1));
    const headers = [], decorations = [surface];
    const children = rows.map(entry => {
      const id = entry.key, item = entry.item, h = rowHeight(entry.kind);
      if (entry.kind !== 'item') {
        const child = entry.kind === 'separator'
          ? SpectrumFoundation.rect(`${key}:${id}:separator`, 2, 6, inner - 4, 1, 0, p.border)
          : SpectrumFoundation.text(`${key}:${id}:heading`, ui.str(item.label, ''), 8, 0, inner - 14, h,
            { size: 13, color: p.muted, strong: true });
        const row = control.decoration(ui.stack({ key: `${key}:${id}:row`,
          style: { width: inner, height: h, flexShrink: 0 }, interactive: false, children: child }));
        decorations.push(row);
        return row;
      }
      const k = `${key}:item:${id}`, disabled = entry.blocked;
      const shortcut = ui.str(item.shortcut, ''), shortcutW = shortcut ? Math.min(92, inner * .38) : 0;
      const left = props.selectionMode && props.selectionMode !== 'none' ? 32 : 12;
      const labelW = inner - left - 12 - (shortcutW ? shortcutW + 8 : 0);
      const body = [SpectrumFoundation.rect(`${k}:state`, 0, 1, inner, h - 2, 6, '#00000000', undefined, 0, {
        stateSource: 'parent', fillReactive: { base: p.text, alphaBase: entry.focused ? .09 : 0,
          alphaTerms: disabled ? {} : { hover: .08, selected: .09, press: .12 } },
      }), SpectrumFoundation.text(`${k}:label`, ui.str(item.label, id), left, 0, labelW, h,
        { size: 16, color: disabled ? p.disabled : p.text })];
      if (shortcut) body.push(SpectrumFoundation.text(`${k}:shortcut`, shortcut, inner - 12 - shortcutW,
        0, shortcutW, h, { size: 13, color: disabled ? p.disabled : p.muted, align: 'right' }));
      if (entry.selected) body.push(ui.svg({ key: `${k}:check`, asset: 'check',
        tint: disabled ? p.disabled : p.accent, interactive: false, style: ui.absolute(8, (h - 16) / 2, 16, 16) }));
      const row = navigationButton({ key: k, entry, children: body, reducedMotion: props.reducedMotion ?? false,
        style: { width: inner, height: h, flexShrink: 0, clip: true, overflow: 'hidden' } });
      headers.push(row);
      return row;
    });
    const flow = ui.column({ key: `${key}:rows`, style: ui.absolute(8, 8, inner, height - 16),
      interactive: false, pointerEvents: 'none', children });
    const root = ui.stack({ key, style: { width: w, height }, interactive: false, pointerEvents: 'none',
      children: [surface, flow] });
    return navigationShell(root, headers, decorations, [flow]);
  }
}
