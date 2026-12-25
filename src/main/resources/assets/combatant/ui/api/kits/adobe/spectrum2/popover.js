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

/**
 * Passive popover content surface. Anchor placement, viewport clamping,
 * dismissal and focus containment are owned by the portal/host lifecycle, not
 * by this visual shell. Content uses normal flow so intrinsic size stays valid.
 */
export class SpectrumPopover extends AbstractOverlayComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:popover');
    const p = SpectrumFoundation.colors(props.colors);
    const w = Math.max(195, ui.num(props.width, 320));
    const h = Math.max(112, ui.num(props.height, 156));
    return ui.panel({
      key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, w, h, 12, p.raised, p.border, 1),
        column({
          key: `${key}:body`,
          style: { width: 'fill', height: 'fill', paddingLeft: 20, paddingRight: 20,
            paddingTop: 18, paddingBottom: 12, gap: 8, alignItems: 'stretch' },
        }, [
          baseText(`${key}:heading`, ui.str(props.title, 'Popover'), {
            size: 20, strong: true, color: p.text, height: 32, style: { flexShrink: 0 },
          }),
          baseText(`${key}:content`, ui.str(props.description, 'Additional details.'), {
            size: 16, color: p.muted, wrap: true, maxLines: 4,
            style: { flexGrow: 1, minHeight: 0 },
          }),
        ]),
      ],
    });
  }
}
