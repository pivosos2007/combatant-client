/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { fieldClearAction, fieldFocusAction, fieldTextModel } from '../../common/field.js';
import { SpectrumFoundation } from './foundation.js';

export class SpectrumSearchField extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:search');
    const palette = SpectrumFoundation.colors(props.colors);
    const width = Math.max(220, ui.num(props.width, 420));
    const field = fieldTextModel(props);
    const focusAction = fieldFocusAction(props);
    const clearAction = fieldClearAction(props);
    const disabled = field.disabled;
    const hasFocusAction = focusAction !== undefined;
    const hasClearAction = clearAction !== undefined;
    const blocked = field.blocked;
    const focused = field.focused && !blocked && hasFocusAction;
    const labelHidden = props.labelHidden === true;
    const top = labelHidden ? 0 : 30;
    const value = field.value;
    const scrollOffset = field.scrollOffset;
    const textWidth = Math.max(1, width - 88);
    const caretX = Math.max(0, field.caretOffset) - scrollOffset;
    const selectionX = Math.max(0, field.selectionStart) - scrollOffset;
    const selectionEnd = Math.max(0, field.selectionEnd) - scrollOffset;
    const textNodes = [];
    if (focused && value && selectionEnd > selectionX) {
      textNodes.push(SpectrumFoundation.rect(`${key}:selection`, Math.max(0, selectionX), 9,
        Math.max(0, Math.min(textWidth, selectionEnd) - Math.max(0, selectionX)), 27, 2,
        SpectrumFoundation.withOpacity(palette.accent, .35)));
    }
    textNodes.push(SpectrumFoundation.text(`${key}:text`, value || props.placeholder || 'Search:',
      -scrollOffset, 0, textWidth + scrollOffset, 44,
      { size: 17, color: disabled ? palette.disabled : value ? palette.text : palette.muted }));
    if (focused && selectionEnd <= selectionX) {
      textNodes.push(SpectrumFoundation.rect(`${key}:caret`,
        Math.max(0, Math.min(textWidth - 2, caretX)), 11, 1.5, 23, 0, palette.text));
    }
    const children = [
      ...(!labelHidden ? [SpectrumFoundation.text(`${key}:label`, props.label || 'Search', 0, 0, width, 24, {
        size: 16, strong: true, color: disabled ? palette.disabled : palette.text,
      })] : []),
      SpectrumFoundation.rect(`${key}:field`, 0, top, width, 44, 8,
        disabled ? palette.disabledSurface : palette.field, disabled ? palette.disabled : palette.border, 1, {
          stateSource: 'parent',
          strokeReactive: {
            base: disabled ? palette.disabled : palette.border, mix: palette.accent, mixTerms: { focusVisual: 1 },
          },
          strokeWidthMorphSignal: 'focusVisual', strokeWidthMorphTo: 2,
        }),
      ui.svg({
        key: `${key}:glass`, asset: 'search', tint: disabled ? palette.disabled : palette.muted,
        interactive: false, style: ui.absolute(13, top + 12, 20, 20),
      }),
      ui.stack({
        key: `${key}:value-viewport`, style: ui.absolute(43, top, textWidth, 44, { overflow: 'hidden' }),
        interactive: false, pointerEvents: 'none', children: textNodes,
      }),
    ];
    if (value && !blocked && hasClearAction) {
      children.push(ui.button({
        key: `${key}:clear`, onClick: clearAction,
        style: ui.absolute(width - 41, top + 3, 37, 38, { cursor: 'pointer' }),
        interactive: true, children: [ui.svg({
          key: `${key}:clear-icon`, asset: 'x', tint: palette.text, interactive: false,
          style: ui.absolute(10, 9, 18, 18),
        })],
      }));
    }
    const rootDisabled = blocked || !(hasFocusAction || (value && hasClearAction));
    return ui.button({
      key, style: ui.absolute(0, 0, width, top + 44, hasFocusAction ? { cursor: 'text' } : {}),
      disabled: rootDisabled, interactive: hasFocusAction, pointerEvents: hasFocusAction ? 'auto' : 'none',
      stateValues: { focusVisual: focused, disabled: rootDisabled },
      stateMotions: { focusVisual: { durationMs: 150, easing: 'ease-out-cubic' } },
      ...(hasFocusAction ? { onClick: focusAction } : {}), children,
    });
  }
}
