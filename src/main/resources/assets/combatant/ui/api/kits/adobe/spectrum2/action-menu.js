/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { menu } from '../../../menu.js';
import { SpectrumFoundation } from './foundation.js';
import { navigationButton } from './navigation-presentation.js';

export class SpectrumActionMenu {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:action-menu'), p = SpectrumFoundation.colors(props.colors);
    const w = Math.max(96, ui.num(props.width, 135)), h = 36;
    // Open is an owner-published presentation state, never an opening command.
    const open = props.open ?? false;
    if (typeof open !== 'boolean') throw new TypeError('Menu open must be boolean.');
    const [row] = menu.project([{ id: key, onClick: props.onClick }],
      { disabled: props.disabled, readOnly: props.readOnly });
    const entry = { ...row, selected: open, open }, disabled = row.blocked;
    return navigationButton({ key, entry, expanded: true, reducedMotion: props.reducedMotion ?? false,
      style: { width: w, height: h }, children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, w, h, 8, disabled ? p.disabledSurface : p.surface,
          disabled ? p.disabled : p.border, 1, { stateSource: 'parent',
            strokeReactive: { base: disabled ? p.disabled : p.border, mix: disabled ? p.disabled : p.focus, mixTerms: { selected: 1 } } }),
        SpectrumFoundation.rect(`${key}:state`, 0, 0, w, h, 8, '#00000000', undefined, 0, {
          stateSource: 'parent', fillReactive: { base: p.text, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .08, press: .13 } } }),
        SpectrumFoundation.text(`${key}:label`, props.label || 'Actions', 12, 0, w - 43, h,
          { size: 15, color: disabled ? p.disabled : p.text }),
        ui.svg({ key: `${key}:icon`, asset: 'ellipsis', tint: disabled ? p.disabled : p.text,
          interactive: false, style: ui.absolute(w - 29, 9, 18, 18) }),
      ] });
  }
}
