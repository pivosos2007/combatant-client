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

export class SpectrumSwitch extends AbstractSelectionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:switch');
    const p = SpectrumFoundation.colors(props.colors);
    const selected = props.selected === true;
    const disabled = props.disabled === true;
    const emphasized = props.emphasized === true;
    const label = ui.str(props.label, '');
    const width = label ? Math.max(96, ui.num(props.width, 360)) : 54;
    const tone = disabled ? p.disabled : emphasized ? p.accent : p.control;
    const trackOff = disabled ? p.disabledSurface : p.surface;
    const height = label ? 40 : 32;
    return ui.button({
      key, style: ui.absolute(0, 0, width, height, { cursor: SpectrumFoundation.cursor(disabled) }),
      interactive: true, disabled, stateValues: { selected, disabled },
      stateMotions: {
        selected: { durationMs: 185, easing: 'ease-out-cubic' }, focus: { durationMs: 110, easing: 'ease-out-cubic' },
        hover: { durationMs: 115, easing: 'ease-out-cubic' }, press: { durationMs: 85, easing: 'ease-out-cubic' },
      },
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim() ? {} : { onClick: props.onClick }),
      children: [
        SpectrumFoundation.rect(`${key}:track`, 0, 4, 54, 24, 12, trackOff, disabled ? p.disabled : p.controlMuted, 2, {
          stateSource: 'parent', fillReactive: { base: trackOff, mix: tone, mixTerms: { selected: 1 } },
          strokeReactive: {
            base: disabled ? p.disabled : p.controlMuted, mix: tone, mixTerms: { selected: 1 },
          },
        }),
        SpectrumFoundation.rect(`${key}:hover`, 0, 4, 54, 24, 12, '#00000000', undefined, 0, {
          stateSource: 'parent',
          fillReactive: { base: p.text, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .075, press: .13 } },
        }),
        SpectrumFoundation.rect(`${key}:thumb`, 6, 8, 16, 16, 8, disabled ? p.disabled : p.control, undefined, 0, {
          stateSource: 'parent', translateXTo: 26, translateXSignal: 'selected',
          fillReactive: {
            base: disabled ? p.disabled : p.control, mix: p.background, mixTerms: { selected: 1 },
          },
        }),
        ...(label ? [SpectrumFoundation.text(`${key}:label`, label, 72, -4, Math.max(1, width - 72), 40, {
          size: 18, color: disabled ? p.disabled : p.text,
        })] : []),
        SpectrumFoundation.rect(`${key}:focus`, 0, 2, 54, 28, 14, '#00000000', p.focus, 2, {
          stateSource: 'parent',
          strokeReactive: { base: p.focus, alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 1 } },
        }),
      ],
    });
  }
}
