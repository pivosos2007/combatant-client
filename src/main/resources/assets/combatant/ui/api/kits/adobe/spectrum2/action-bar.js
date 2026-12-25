/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { row, column, icon as baseIcon, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumActionButton } from './action-button.js';

/**
 * Selection-scoped action bar. Count, clear control and actions participate in
 * native row/column flow; only the surface and hover fills are passive layers.
 */
export class SpectrumActionBar extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:action-bar');
    const p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(240, ui.num(props.width, 560));
    const count = props.selectedItemCount === 'all' ? 'all'
      : Math.max(0, Math.floor(ui.num(props.selectedItemCount, 0)));
    if (count === 0) return SpectrumFoundation.surface(key, width, 0, []);
    const compact = width < 540;
    const emphasized = !!props.emphasized;
    const height = compact ? 112 : 60;
    const bg = emphasized ? p.accent : p.raised;
    const fg = emphasized ? p.onAccent : p.text;
    const items = (Array.isArray(props.items) ? props.items : []).slice(0, compact ? 3 : 4);
    const size = compact ? 34 : 36, gap = 6;
    const actionsWidth = width - 32;
    const preferredWidth = Math.min(compact ? 112 : 100,
      Math.max(68, (actionsWidth - gap * Math.max(0, items.length - 1)) / Math.max(1, items.length)));
    const clear = ui.button({
      key: `${key}:clear`,
      style: { width: 32, height: 34, flexShrink: 0, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center', cursor: 'pointer' },
      interactive: true,
      ...(typeof props.onClear === 'string' && props.onClear.trim() ? { onClick: props.onClear } : {}),
      stateMotions: { hover: { durationMs: 110, easing: 'ease-out-cubic' },
        press: { durationMs: 85, easing: 'ease-out-cubic' } },
      children: [
        SpectrumFoundation.rect(`${key}:clear:hover`, 0, 1, 32, 32, 6, '#00000000', undefined, 0, {
          stateSource: 'parent',
          fillReactive: { base: fg, alphaBase: 0, alphaTerms: { hover: .12, press: .22 } },
        }),
        baseIcon(`${key}:clear:icon`, 'x', { tint: fg, width: 18, height: 18 }),
      ],
    });
    const countNode = baseText(`${key}:count`, count === 'all' ? 'All selected' : `${count} selected`, {
      size: 16, strong: true, color: fg,
      style: { flexGrow: 1, flexShrink: 1, minWidth: 0 },
    });
    const actionButtons = items.map((item, i) => {
      const id = ui.str(item.id, `action-${i}`);
      const node = SpectrumActionButton.render({ key: `${key}:action:${id}`, label: item.label,
        width: preferredWidth, height: size, size: 'M', quiet: true,
        disabled: !!item.disabled, onClick: item.onClick });
      return node;
    });
    const content = compact
      ? column({
          key: `${key}:content`,
          style: { width: 'fill', height: 'fill', paddingLeft: 16, paddingRight: 16,
            paddingTop: 10, paddingBottom: 10, gap: 8, justifyContent: 'space-between' },
        }, [
          row({ key: `${key}:summary`, style: { width: 'fill', height: 34, gap: 6,
            alignItems: 'center', justifyContent: 'start' } }, [clear, countNode]),
          row({ key: `${key}:actions`, style: { width: 'fill', height: size, gap,
            alignItems: 'center', justifyContent: 'start', flexWrap: 'nowrap' } }, actionButtons),
        ])
      : row({
          key: `${key}:content`,
          style: { width: 'fill', height: 'fill', paddingLeft: 8, paddingRight: 16,
            paddingTop: 12, paddingBottom: 12, gap: 6, alignItems: 'center', justifyContent: 'start' },
        }, [
          clear,
          countNode,
          row({ key: `${key}:actions`, style: { height: size, gap, alignItems: 'center',
            justifyContent: 'end', flexShrink: 0 } }, actionButtons),
        ]);
    return ui.stack({
      key, style: { width, height }, interactive: false, pointerEvents: 'none',
      children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, width, height, 12, bg,
          emphasized ? undefined : p.border, emphasized ? 0 : 1),
        content,
      ],
    });
  }
}
