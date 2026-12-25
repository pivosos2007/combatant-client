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

export class SpectrumCheckbox extends AbstractSelectionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:checkbox');
    const p = SpectrumFoundation.colors(props.colors);
    const active = props.selected === true || props.indeterminate === true;
    const disabled = props.disabled === true;
    const label = ui.str(props.label, '');
    const width = Math.max(40, ui.num(props.width, label ? 280 : 40));
    const emphasized = props.emphasized === true;
    const tone = emphasized ? p.accent : p.control;
    const stroke = disabled ? p.disabled : p.controlMuted;
    const activeFill = disabled ? p.disabledSurface : tone;
    const markTone = disabled ? p.disabled : p.background;
    return ui.button({
      key, style: ui.absolute(0, 0, width, 40, { cursor: SpectrumFoundation.cursor(disabled) }),
      interactive: true, disabled, stateValues: { selected: active, disabled },
      stateMotions: {
        selected: { durationMs: 150, easing: 'ease-out-cubic' },
        focus: { durationMs: 110, easing: 'ease-out-cubic' }, hover: kitMotions.hover, press: kitMotions.press,
      },
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim() ? {} : { onClick: props.onClick }),
      children: [
        SpectrumFoundation.rect(`${key}:box`, 10, 10, 20, 20, 4, '#00000000', stroke, 2, {
          stateSource: 'parent',
          fillReactive: { base: activeFill, alphaBase: 0, alphaTerms: { selected: 1 } },
          strokeReactive: { base: stroke, mix: activeFill, mixTerms: { selected: 1 } },
        }),
        ...(props.indeterminate === true
          ? [SpectrumFoundation.rect(`${key}:mixed`, 14, 19, 12, 2, 1, markTone, undefined, 0, {
            stateSource: 'parent',
            fillReactive: { base: markTone, alphaBase: 0, alphaTerms: { selected: 1 } },
          })]
          : [ui.svg({
            key: `${key}:mark`, asset: 'check', tint: markTone, interactive: false,
            stateSource: 'parent', style: ui.absolute(12, 12, 16, 16),
            tintReactive: { base: markTone, alphaBase: 0, alphaTerms: { selected: 1 } },
          })]),
        ...(label ? [SpectrumFoundation.text(`${key}:label`, label, 49, 0, Math.max(1, width - 49), 40, {
          size: 18, color: disabled ? p.disabled : p.text,
        })] : []),
        SpectrumFoundation.rect(`${key}:focus`, 6, 6, 28, 28, 7, '#00000000', p.focus, 2, {
          stateSource: 'parent',
          strokeReactive: { base: p.focus, alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 1 } },
        }),
      ],
    });
  }
}
