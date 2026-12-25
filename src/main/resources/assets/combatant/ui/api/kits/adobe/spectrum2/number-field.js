/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { kitMotions } from '../../common/base.js';

export class SpectrumNumberField extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:number');
    const p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(160, ui.num(props.width, 300));
    const disabled = props.disabled === true;
    const readOnly = props.readOnly === true;
    const invalid = props.invalid === true;
    const editable = !disabled && !readOnly;
    const focus = editable && props.focused === true;
    const sizes = { S: 32, M: 40, L: 48, XL: 56 };
    const fieldHeight = sizes[ui.str(props.size, 'M').toUpperCase()] || sizes.M;
    const fieldY = props.labelHidden ? 0 : 30;
    const stepWidth = props.hideStepper ? 0 : 42;
    const message = invalid ? (props.hideErrorMessage ? '' : ui.str(props.errorMessage, 'Enter a valid number.'))
      : ui.str(props.description, '');
    const value = props.value === null || props.value === undefined ? '-' : String(props.value);
    const label = ui.str(props.label, 'Number') + (props.required
      ? (props.necessityIndicator === 'label' ? ' (required)' : ' *') : '');
    const scroll = Math.max(0, ui.num(props.scrollOffset, 0));
    const inputWidth = Math.max(1, width - stepWidth - 26);
    const caret = Math.max(0, ui.num(props.caretOffset, 0) - scroll);
    const start = ui.num(props.selectionStart, 0) - scroll;
    const end = ui.num(props.selectionEnd, 0) - scroll;
    const fieldText = [
      ...(focus && end > start ? [SpectrumFoundation.rect(`${key}:selection`,
        Math.max(0, start), 6, Math.max(0, Math.min(inputWidth, end) - Math.max(0, start)), 27, 2,
        SpectrumFoundation.withOpacity(p.accent, .32))] : []),
      SpectrumFoundation.text(`${key}:value`, value + (focus ? '' : ui.str(props.suffix, '')),
        -scroll, 0, inputWidth + scroll, fieldHeight, { size: 17, color: disabled ? p.disabled : p.text }),
      ...(focus && end <= start ? [SpectrumFoundation.rect(`${key}:caret`,
        Math.min(inputWidth - 2, Math.max(0, caret)), 9, 1.5, fieldHeight - 18, 0, p.text)] : []),
    ];
    const children = [
      ...(!props.labelHidden ? [SpectrumFoundation.text(`${key}:label`, label, 0, 0, width, 24, {
        size: 16, strong: true, color: disabled ? p.disabled : p.text,
      })] : []),
      SpectrumFoundation.rect(`${key}:background`, 0, fieldY, width, fieldHeight, 7,
        disabled ? p.disabledSurface : p.field,
        invalid ? ui.str(props.invalidStroke, p.danger) : focus ? p.accent : p.border, focus || invalid ? 2 : 1),
      ui.stack({
        key: `${key}:viewport`, style: ui.absolute(14, fieldY, inputWidth, fieldHeight, { overflow: 'hidden' }),
        interactive: false, pointerEvents: 'none', children: fieldText,
      }),
      ...(message ? [SpectrumFoundation.text(`${key}:help`, message, 0, fieldY + fieldHeight + 4, width, 30, {
        size: 14, color: disabled ? p.disabled : invalid ? p.danger : p.muted, wrap: true, maxLines: 2,
      })] : []),
    ];
    if (stepWidth) {
      children.push(ui.shape({
        key: `${key}:split`, shape: 'rect', interactive: false,
        style: ui.absolute(width - stepWidth, fieldY, 1, fieldHeight), fill: p.border,
      }));
      for (const [id, up, y] of [['inc', true, fieldY], ['dec', false, fieldY + fieldHeight / 2]]) {
        const inactive = !editable || (up ? props.maxReached === true : props.minReached === true);
        const h = fieldHeight / 2;
        children.push(ui.button({
          key: `${key}:${id}`,
          style: ui.absolute(width - stepWidth + 1, y, stepWidth - 2, h,
            { cursor: SpectrumFoundation.cursor(inactive) }),
          interactive: true, disabled: inactive, stateValues: { disabled: inactive },
          stateMotions: { hover: kitMotions.hover, press: kitMotions.press },
          ...(!inactive ? { onClick: up ? props.onIncrement : props.onDecrement } : {}),
          children: [
            SpectrumFoundation.rect(`${key}:${id}:hover`, 0, 0, stepWidth - 2, h, 3, '#00000000', undefined, 0, {
              stateSource: 'parent',
              fillReactive: { base: p.text, alphaBase: 0, alphaTerms: inactive ? {} : { hover: .07, press: .12 } },
            }),
            ui.svg({
              key: `${key}:${id}:icon`, asset: up ? 'chevron-up' : 'chevron-down',
              tint: inactive ? p.disabled : p.text, interactive: false,
              style: ui.absolute((stepWidth - 20) / 2, (h - 16) / 2, 16, 16),
            }),
          ],
        }));
      }
      children.push(ui.shape({
        key: `${key}:step:divider`, shape: 'rect', interactive: false,
        style: ui.absolute(width - stepWidth, fieldY + fieldHeight / 2, stepWidth, 1), fill: p.border,
      }));
    }
    children.push(ui.button({
      key, style: ui.absolute(0, 0, width - stepWidth, fieldY + fieldHeight, {
        cursor: editable ? 'text' : SpectrumFoundation.cursor(disabled),
      }),
      interactive: true, disabled, stateValues: { disabled },
      stateMotions: { hover: kitMotions.hover, press: kitMotions.press },
      ...(editable && typeof props.onFocus === 'string' && props.onFocus.trim() ? { onClick: props.onFocus } : {}),
      children: [SpectrumFoundation.rect(`${key}:hover`, 0, fieldY, width - stepWidth, fieldHeight, 7,
        '#00000000', undefined, 0, {
          stateSource: 'parent',
          fillReactive: { base: p.text, alphaBase: 0, alphaTerms: editable ? { hover: .055, press: .10 } : {} },
        })],
    }));
    return ui.stack({
      key: `${key}:root`, style: ui.absolute(0, 0, width, fieldY + fieldHeight + (message ? 34 : 0)),
      interactive: false, pointerEvents: 'none', children,
    });
  }
}
