/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSelectionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { kitMotions } from '../../common/base.js';

export class SpectrumRadio extends AbstractSelectionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:radio');
    const p = SpectrumFoundation.colors(props.colors);
    const selected = props.selected === true;
    const disabled = props.disabled === true;
    const sizeKey = ui.str(props.size, 'M').toUpperCase();
    const diameter = { S: 16, M: 18, L: 20, XL: 22 }[sizeKey] || 18;
    const height = Math.max(38, diameter + 16);
    const label = ui.str(props.label, '');
    const width = Math.max(40, ui.num(props.width, label ? 174 : height));
    const left = (height - diameter) / 2;
    const ring = disabled ? p.disabled : props.emphasized === true ? p.accent : p.control;
    return ui.button({
      key, style: ui.absolute(0, 0, width, height, { cursor: SpectrumFoundation.cursor(disabled) }),
      interactive: true, disabled, stateValues: { selected, disabled },
      stateMotions: { selected: { durationMs: 145, easing: 'ease-out-cubic' }, focus: { durationMs: 120, easing: 'ease-out-cubic' } },
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim() ? {} : { onClick: props.onClick }),
      children: [
        SpectrumFoundation.rect(`${key}:ring`, left, left, diameter, diameter, diameter / 2,
          '#00000000', ring, 2, { stateSource: 'parent', strokeWidthMorphSignal: 'selected', strokeWidthMorphTo: 5 }),
        SpectrumFoundation.rect(`${key}:focus`, left - 5, left - 5, diameter + 10, diameter + 10,
          (diameter + 10) / 2, '#00000000', p.focus, 2, {
            stateSource: 'parent',
            strokeReactive: { base: p.focus, alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 1 } },
          }),
        ...(label ? [SpectrumFoundation.text(`${key}:label`, label, height + 2, 0,
          Math.max(1, width - height - 2), height, { size: 16, color: disabled ? p.disabled : p.text })] : []),
      ],
    });
  }
}
