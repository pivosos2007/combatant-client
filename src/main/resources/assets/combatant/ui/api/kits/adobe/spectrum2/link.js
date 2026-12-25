/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { row, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';

export class SpectrumLink extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:link');
    const p = SpectrumFoundation.colors(props.colors);
    const label = ui.str(props.label, 'Link');
    const quiet = props.quiet === true;
    const disabled = props.disabled === true;
    const width = Math.max(48, ui.num(props.width, 168));
    const height = Math.max(28, ui.num(props.height, 36));
    const color = disabled ? p.disabled
      : props.staticColor === 'white' ? '#FFFFFFFF'
        : props.staticColor === 'black' ? '#FF000000'
          : props.variant === 'secondary' ? p.text : p.accent;
    const children = [
      ...(!quiet ? [SpectrumFoundation.rect(`${key}:underline`, 1, height - 6, width - 2, 1, 0, color)] : []),
      SpectrumFoundation.rect(`${key}:focus`, 0, 2, width, height - 4, 4, '#00000000', p.focus, 2, {
        stateSource: 'parent',
        strokeReactive: { base: p.focus, alphaBase: 0, alphaTerms: { focusVisible: 1 } },
      }),
      row({ key: `${key}:content`, style: { width: 'fill', height: 'fill', paddingLeft: 1,
        paddingRight: 1, alignItems: 'center', justifyContent: 'start' } }, [
        baseText(`${key}:text`, label, { size: 17, strong: !quiet, color, align: 'left',
          style: { flexGrow: 1, minWidth: 0, textAlign: 'left' } }),
      ]),
    ];
    return ui.button({
      key, style: { width, height, cursor: SpectrumFoundation.cursor(disabled) },
      interactive: true, disabled, stateValues: { disabled },
      stateMotions: {
        hover: { durationMs: 120, easing: 'ease-out-cubic' },
        press: { durationMs: 85, easing: 'ease-out-cubic' },
        focus: { durationMs: 110, easing: 'ease-out-cubic' },
      },
      ...(!disabled && typeof props.onClick === 'string' && props.onClick.trim()
        ? { onClick: props.onClick } : {}),
      children,
    });
  }
}
