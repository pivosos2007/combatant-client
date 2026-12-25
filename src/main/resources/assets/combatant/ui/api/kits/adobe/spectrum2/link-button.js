/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { icon as baseIcon, kitMotions, row, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';

export class SpectrumLinkButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:link-button');
    const p = SpectrumFoundation.colors(props.colors);
    const disabled = props.disabled === true;
    const quiet = props.quiet === true;
    const width = Math.max(90, ui.num(props.width, 182));
    const height = ui.num(props.height, 40);
    const color = disabled ? p.disabled : props.variant === 'secondary' ? p.text : p.accent;
    return ui.button({
      key, style: { width, height, cursor: SpectrumFoundation.cursor(disabled) },
      interactive: true, disabled, stateValues: { disabled },
      stateMotions: { hover: kitMotions.hover, press: kitMotions.press, focus: kitMotions.focus },
      ...(!disabled && typeof props.onClick === 'string' && props.onClick.trim()
        ? { onClick: props.onClick } : {}),
      children: [
        SpectrumFoundation.rect(`${key}:hover`, 0, 0, width, height, 7, '#00000000', undefined, 0, {
          stateSource: 'parent',
          fillReactive: { base: p.text, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .07, press: .12 } },
        }),
        row({ key: `${key}:content`, style: { width: 'fill', height: 'fill', paddingLeft: 10,
          paddingRight: 8, gap: 6, alignItems: 'center', justifyContent: 'space-between' } }, [
          baseText(`${key}:label`, ui.str(props.label, 'Learn more'), {
            size: 16, strong: !quiet, color, align: 'left',
            style: { flexGrow: 1, flexShrink: 1, minWidth: 0, textAlign: 'left' },
          }),
          baseIcon(`${key}:arrow`, 'chevron-right', { tint: color, width: 18, height: 18 }),
        ]),
      ],
    });
  }
}
