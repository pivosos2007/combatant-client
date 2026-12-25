/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractOverlayComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { column, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';

export class SpectrumContextualHelp extends AbstractOverlayComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:contextual-help'), p = SpectrumFoundation.colors(props.colors);
    const size = props.size === 'S' ? 32 : 24, disabled = !!props.disabled;
    const glyph = props.variant === 'info' ? 'i' : '?';
    return ui.button({
      key, style: { width: size, height: size, cursor: SpectrumFoundation.cursor(disabled) },
      interactive: true, stateValues: { disabled, selected: !!props.open },
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim()
        ? {} : { onClick: props.onClick }),
      children: [
        SpectrumFoundation.rect(`${key}:hover`, 0, 0, size, size, size / 2, '#00000000', undefined, 0,
          { stateSource: 'parent', fillReactive: { base: p.text, alphaBase: 0,
            alphaTerms: disabled ? {} : { hover: .1, press: .16 } } }),
        SpectrumFoundation.rect(`${key}:circle`, (size - 18) / 2, (size - 18) / 2, 18, 18, 9,
          '#00000000', disabled ? p.disabled : p.muted, 1.5),
        baseText(`${key}:icon`, glyph, { size: 14, strong: true, align: 'center',
          color: disabled ? p.disabled : p.muted, verticalAlign: 'center',
          style: { position: 'absolute', width: size, height: size, textAlign: 'center' } }),
      ],
    });
  }
  static popover(props = {}) {
    const key = ui.str(props.key, 's2:contextual-help:popover'),
      p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(200, ui.num(props.width, 310));
    const hasFooter = !!props.footer;
    const h = hasFooter ? 158 : 128;
    return ui.stack({
      key, style: { width, height: h }, interactive: false, pointerEvents: 'none',
      children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, width, h, 12, p.raised, p.border, 1),
        column({
          key: `${key}:body`,
          style: { width: 'fill', height: 'fill', paddingLeft: 18, paddingRight: 18,
            paddingTop: 13, paddingBottom: 13, gap: 6, alignItems: 'stretch', justifyContent: 'start' },
        }, [
          baseText(`${key}:title`, ui.str(props.title, 'Help'), { size: 18, strong: true,
            color: p.text, height: 28, style: { flexShrink: 0 } }),
          baseText(`${key}:content`, ui.str(props.content, ''), { size: 15, color: p.muted,
            wrap: true, maxLines: 3, style: { flexGrow: 1, minHeight: 0 } }),
          ...(hasFooter ? [baseText(`${key}:footer`, props.footer, { size: 14, strong: true,
            color: p.accent, height: 26, style: { flexShrink: 0 } })] : []),
        ]),
      ],
    });
  }
}
