/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractOverlayComponent } from '../../common/abstract.js';

/* Spectrum 2-inspired implementation; not Adobe source code. */
import { ui } from '../../../ui.js';
import { column, row, icon as baseIcon, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumButton } from './button.js';

/**
 * Alert dialog content with host-controlled lifecycle phase. The surface is a
 * passive layer; title, description and actions participate in native flow.
 * Action keys remain raw for the existing overlay focus router.
 */
export class SpectrumDialog extends AbstractOverlayComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:alert-dialog');
    const full = SpectrumFoundation.colors(props.colors);
    const phase = Math.max(0, Math.min(1, ui.num(props.progress, 1)));
    const variant = ui.str(props.variant, 'confirmation');
    const compact = !!props.compact;
    const w = Math.max(290, ui.num(props.width, 512));
    const title = ui.str(props.title, 'Confirm action');
    const description = ui.str(props.description, props.message || '');
    const cancelLabel = props.cancelLabel === null ? '' : ui.str(props.cancelLabel, 'Cancel');
    const secondaryLabel = ui.str(props.secondaryActionLabel, '');
    const primaryLabel = ui.str(props.primaryActionLabel, props.confirmLabel || 'Confirm');
    const count = 1 + (cancelLabel ? 1 : 0) + (secondaryLabel ? 1 : 0);
    const stackButtons = compact || w < (count === 3 ? 462 : 382);
    const h = stackButtons ? 316 + (count === 3 ? 42 : 0) : 252;
    const fade = c => SpectrumFoundation.withOpacity(c, phase);
    const p = Object.fromEntries(Object.entries(full).map(([k, v]) => [k, fade(v)]));
    const destructive = variant === 'destructive';
    const iconName = variant === 'warning' ? 'spectrum2/alert-warning'
      : variant === 'error' ? 'spectrum2/alert-error' : null;
    const iconColor = variant === 'warning' ? '#FFF3B34B' : full.danger;
    const defs = [];
    if (cancelLabel) defs.push({ id: 'cancel', label: cancelLabel, variant: 'secondary', outline: true,
      onClick: props.onCancel });
    if (secondaryLabel) defs.push({ id: 'secondary', label: secondaryLabel, variant: 'secondary', outline: true,
      disabled: !!props.isSecondaryActionDisabled, onClick: props.onSecondary });
    defs.push({ id: 'confirm', label: primaryLabel, variant: destructive ? 'negative'
      : variant === 'confirmation' ? 'accent' : 'primary', outline: variant !== 'confirmation',
      disabled: !!props.isPrimaryActionDisabled, onClick: props.onConfirm });
    const actionW = stackButtons ? Math.max(130, w - 64) : count === 3 ? 126 : 146;
    const actionNodes = defs.map(d => SpectrumButton.render({ key: `${key}:${d.id}`,
      variant: d.variant, outline: d.outline, disabled: d.disabled, label: d.label,
      width: actionW, onClick: d.onClick, colors: p }));
    const header = row({
      key: `${key}:header`,
      style: { width: 'fill', gap: 10, alignItems: 'center', justifyContent: 'start' },
    }, [
      ...(iconName ? [baseIcon(`${key}:icon`, iconName, { tint: fade(iconColor), width: 24, height: 24 })] : []),
      baseText(`${key}:title`, title, { size: 23, strong: true, color: fade(full.text),
        wrap: true, maxLines: 2, style: { flexGrow: 1, flexShrink: 1, minWidth: 0 } }),
    ]);
    const actions = stackButtons
      ? column({ key: `${key}:actions`, style: { width: 'fill', gap: 8, alignItems: 'stretch' } }, actionNodes)
      : row({ key: `${key}:actions`, style: { width: 'fill', height: 40, gap: 10,
          alignItems: 'center', justifyContent: 'end' } }, actionNodes);
    return ui.stack({
      key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, w, h, 12, fade(full.raised), fade(full.border), 1),
        column({
          key: `${key}:body`,
          style: { width: 'fill', height: 'fill', paddingLeft: 32, paddingRight: 32,
            paddingTop: 25, paddingBottom: 32, gap: 14, alignItems: 'stretch', justifyContent: 'start' },
        }, [
          header,
          baseText(`${key}:content`, description, { size: 17, color: fade(full.muted),
            wrap: true, maxLines: 4, style: { flexGrow: stackButtons ? 0 : 1, minHeight: 0 } }),
          ...(stackButtons ? [ui.spacer({ key: `${key}:spacer`, interactive: false, pointerEvents: 'none', style: { flexGrow: 1, minHeight: 0 } })] : []),
          actions,
        ]),
      ],
    });
  }
}
