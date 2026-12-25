/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractOverlayComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { column, row, icon as baseIcon, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';

function toastIcon(key, variant, messageKey) {
  if (variant === 'informative') {
    return [
      ui.shape({ key: `${key}:info:ring`, shape: 'circle', interactive: false,
        pointerEvents: 'none', style: { width: 20, height: 20 }, fill: '#00000000',
        stroke: '#FFFFFFFF', strokeWidth: 2 }),
      baseText(`${key}:info:mark`, 'i', { size: 15, strong: true, color: '#FFFFFFFF',
        align: 'center', style: { width: 20, textAlign: 'center' } }),
    ];
  }
  const iconName = { positive: 'check', negative: 'spectrum2/alert-error' }[variant];
  if (!iconName) return [];
  return [baseIcon(`${key}:icon`, iconName, { tint: '#FFFFFFFF', width: 22, height: 22 })];
}

/**
 * Non-modal status feedback. Surface and divider are passive layers; message,
 * optional action and close control participate in native row/column flow.
 */
export class SpectrumToast extends AbstractOverlayComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:toast');
    const p = SpectrumFoundation.colors(props.colors);
    const variant = ui.str(props.variant, 'neutral');
    const width = Math.max(240, ui.num(props.width, 420));
    const message = ui.str(props.message, 'Status updated');
    const actionLabel = ui.str(props.actionLabel, '');
    const hasAction = actionLabel.length > 0;
    const stackAction = hasAction && width < 360;
    const height = stackAction ? 112 : 64;
    const color = { neutral: p.raised, informative: p.accent, positive: '#FF167C55',
      negative: '#FFC44545' }[variant] || p.raised;
    const hasIcon = variant !== 'neutral';
    const messageNode = baseText(`${key}:message`, message, { size: 17, strong: true, color: '#FFFFFFFF',
      wrap: true, maxLines: 2, style: { flexGrow: 1, flexShrink: 1, minWidth: 0 } });
    const close = ui.button({
      key: `${key}:close`,
      style: { width: 28, height: 32, flexShrink: 0, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center', cursor: props.onClose ? 'pointer' : 'default' },
      interactive: true,
      ...(typeof props.onClose === 'string' && props.onClose.trim() ? { onClick: props.onClose } : {}),
      children: [baseIcon(`${key}:close-icon`, 'x', { tint: '#FFFFFFFF', width: 18, height: 18 })],
    });
    const action = hasAction ? ui.button({
      key: `${key}:action`,
      style: { width: 88, height: 34, flexShrink: 0, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center', cursor: props.onAction ? 'pointer' : 'default' },
      interactive: true,
      stateMotions: { hover: { durationMs: 130, easing: 'ease-out-cubic' },
        press: { durationMs: 90, easing: 'ease-out-cubic' } },
      ...(typeof props.onAction === 'string' && props.onAction.trim() ? { onClick: props.onAction } : {}),
      children: [
        SpectrumFoundation.rect(`${key}:action:outline`, 0, 0, 88, 34, 17,
          '#00000000', '#88FFFFFF', 1),
        SpectrumFoundation.rect(`${key}:action:hover`, 0, 0, 88, 34, 17, '#00000000', undefined, 0, {
          stateSource: 'parent',
          fillReactive: { base: '#FFFFFFFF', alphaBase: 0, alphaTerms: { hover: .12, press: .18 } },
        }),
        baseText(`${key}:action:label`, actionLabel, { size: 16, strong: true, color: '#FFFFFFFF',
          align: 'center', style: { textAlign: 'center' } }),
      ],
    }) : null;
    const leadingIcon = toastIcon(key, variant, `${key}:message`);
    const leadingWidth = hasIcon ? 22 : 0;
    const leading = leadingIcon.length
      ? column({ key: `${key}:leading`, style: { width: leadingWidth, height: 24, flexShrink: 0,
          alignItems: 'center', justifyContent: 'center' } }, leadingIcon)
      : null;
    let content;
    if (stackAction) {
      content = column({
        key: `${key}:content`,
        style: { width: 'fill', height: 'fill', paddingLeft: leading ? 18 : 19,
          paddingRight: 8, paddingTop: 10, paddingBottom: 10, gap: 4, alignItems: 'stretch' },
      }, [
        row({ key: `${key}:line`, style: { width: 'fill', gap: 10, alignItems: 'center',
          justifyContent: 'start' } }, [...(leading ? [leading] : []), messageNode, close]),
        row({ key: `${key}:action-row`, style: { width: 'fill', gap: 8, alignItems: 'center',
          justifyContent: 'end' } }, [action]),
      ]);
    } else {
      content = row({
        key: `${key}:content`,
        style: { width: 'fill', height: 'fill', paddingLeft: leading ? 18 : 19,
          paddingRight: 8, gap: 10, alignItems: 'center', justifyContent: 'start' },
      }, [
        ...(leading ? [leading] : []),
        messageNode,
        ...(action ? [action] : []),
        ui.shape({ key: `${key}:close:divider`, shape: 'rect', interactive: false,
          pointerEvents: 'none', style: { width: 1, height: Math.max(0, height - 26), flexShrink: 0 },
          fill: '#66FFFFFF' }),
        close,
      ]);
    }
    return ui.stack({
      key, style: { width, height }, interactive: false, pointerEvents: 'none',
      children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, width, height, 12, color),
        content,
      ],
    });
  }
}
