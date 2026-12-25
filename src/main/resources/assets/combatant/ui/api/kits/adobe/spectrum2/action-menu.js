/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { menu } from '../../../menu.js';
import { row, icon as baseIcon, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';
import { navigationButton } from './navigation-presentation.js';

export class SpectrumActionMenu extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:action-menu'), p = SpectrumFoundation.colors(props.colors);
    const w = Math.max(96, ui.num(props.width, 135)), h = 36;
    // Open is an owner-published presentation state, never an opening command.
    const open = props.open ?? false;
    if (typeof open !== 'boolean') throw new TypeError('Menu open must be boolean.');
    const [entryRow] = menu.project([{ id: key, onClick: props.onClick }],
      { disabled: props.disabled, readOnly: props.readOnly });
    const entry = { ...entryRow, selected: open, open }, disabled = entryRow.blocked;
    const color = disabled ? p.disabled : p.text;
    return navigationButton({
      key, entry, expanded: true, reducedMotion: props.reducedMotion ?? false,
      style: { width: w, height: h },
      children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, w, h, 8,
          disabled ? p.disabledSurface : p.surface, disabled ? p.disabled : p.border, 1, {
            stateSource: 'parent',
            strokeReactive: { base: disabled ? p.disabled : p.border,
              mix: disabled ? p.disabled : p.focus, mixTerms: { selected: 1 } },
          }),
        SpectrumFoundation.rect(`${key}:state`, 0, 0, w, h, 8, '#00000000', undefined, 0, {
          stateSource: 'parent',
          fillReactive: { base: p.text, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .08, press: .13 } },
        }),
        row({ key: `${key}:content`, style: { width: 'fill', height: 'fill', paddingLeft: 12,
          paddingRight: 10, gap: 8, alignItems: 'center', justifyContent: 'start' } }, [
          baseText(`${key}:label`, ui.str(props.label, 'Actions'), {
            size: 15, color, style: { flexGrow: 1, flexShrink: 1, minWidth: 0 },
          }),
          baseIcon(`${key}:icon`, 'ellipsis', { tint: color, width: 18, height: 18 }),
        ]),
      ],
    });
  }
}
