/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { fieldFocusAction, fieldTextModel } from '../../common/field.js';
import { SpectrumFoundation } from './foundation.js';

export class SpectrumTextField extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:field');
    const p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(160, ui.num(props.width, 350));
    const field = fieldTextModel(props);
    const focusAction = fieldFocusAction(props);
    const disabled = field.disabled;
    const hasFocusAction = focusAction !== undefined;
    const blocked = field.blocked || !hasFocusAction;
    const focused = field.focused && !blocked;
    const value = field.value;
    const quiet = props.quiet === true;
    const inline = props.labelHidden === true;
    const top = inline ? 0 : 28;
    const fieldHeight = Math.max(32, ui.num(props.fieldHeight, 44));
    const fontSize = Math.max(12, ui.num(props.fontSize, 17));
    const scroll = field.scrollOffset;
    const viewWidth = Math.max(1, width - 26);
    const start = field.selectionStart - scroll;
    const end = field.selectionEnd - scroll;
    const visible = [
      ...(focused && end > start ? [SpectrumFoundation.rect(`${key}:selection`,
        Math.max(0, start), 8, Math.max(0, Math.min(viewWidth, end) - Math.max(0, start)), fieldHeight - 16, 2,
        SpectrumFoundation.withOpacity(p.accent, .33))] : []),
      SpectrumFoundation.text(`${key}:value`, value || props.placeholder || '', -scroll, 0, viewWidth + scroll,
        fieldHeight, { size: fontSize, color: disabled ? p.disabled : value ? p.text : p.muted, ellipsis: true }),
      ...(focused && end <= start ? [SpectrumFoundation.rect(`${key}:caret`,
        Math.max(0, Math.min(viewWidth - 2, field.caretOffset - scroll)), 10, 1.5, fieldHeight - 20, 0,
        p.text)] : []),
    ];
    const descriptionHeight = inline ? 0 : 0;
    const totalHeight = top + fieldHeight + (props.description ? 28 : descriptionHeight);
    const children = [
      ...(!inline ? [SpectrumFoundation.text(`${key}:label`, props.label || 'Field', 0, 0, width, 24, {
        size: 15, strong: true, color: disabled ? p.disabled : p.text,
      })] : []),
      SpectrumFoundation.rect(`${key}:background`, 0, top, width, fieldHeight, 6,
        disabled ? p.disabledSurface : quiet ? '#00000000' : p.field, disabled ? p.disabled : p.border, 1, {
          stateSource: 'parent',
          strokeReactive: {
            base: disabled ? p.disabled : p.border, mix: p.accent, mixTerms: { focusVisual: 1 },
          },
          strokeWidthMorphSignal: 'focusVisual', strokeWidthMorphTo: 2,
        }),
      ui.stack({
        key: `${key}:viewport`, style: ui.absolute(13, top, viewWidth, fieldHeight, { overflow: 'hidden' }),
        interactive: false, pointerEvents: 'none', children: visible,
      }),
      ...(props.description ? [SpectrumFoundation.text(`${key}:description`, props.description, 0,
        top + fieldHeight + 5, width, 22, { size: 14, color: disabled ? p.disabled : p.muted })] : []),
    ];
    return ui.button({
      key, style: ui.absolute(0, 0, width, top + fieldHeight + (props.description ? 28 : 0),
        hasFocusAction ? { cursor: 'text' } : {}),
      disabled: blocked, interactive: true,
      stateValues: { focusVisual: focused, disabled: blocked },
      stateMotions: { focusVisual: { durationMs: 150, easing: 'ease-out-cubic' } },
      ...(hasFocusAction ? { onClick: focusAction } : {}),
      children,
    });
  }
}
