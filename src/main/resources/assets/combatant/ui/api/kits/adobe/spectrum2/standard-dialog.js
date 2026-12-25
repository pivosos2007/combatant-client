/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractOverlayComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { column, row, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumButton } from './button.js';

/**
 * Standard dialog content on the shared column/row flow. The host owns modal
 * focus, blocking, dismissal and return focus; action keys remain stable for
 * the existing overlay router.
 */
export class SpectrumStandardDialog extends AbstractOverlayComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:standard-dialog'), p = SpectrumFoundation.colors(props.colors);
    const w = Math.max(286, ui.num(props.width, 480)), compact = w < 410;
    const h = Math.max(270, ui.num(props.height, 296));
    const buttonW = compact ? Math.min(150, (w - 66) / 2) : 126;
    const actions = [
      { id: 'cancel', label: 'Cancel', variant: 'secondary', outline: true, onClick: props.onCancel },
      { id: 'confirm', label: ui.str(props.confirmLabel, 'Save'), variant: 'accent',
        onClick: props.onConfirm },
    ];
    const actionNodes = actions.map(action => {
      const node = SpectrumButton.render({ key: `${key}:${action.id}`, width: buttonW,
        label: action.label, variant: action.variant, outline: action.outline,
        onClick: action.onClick, colors: p });
      return node;
    });
    return ui.panel({
      key, style: { width: w, height: h }, interactive: false, pointerEvents: 'none',
      children: [
        SpectrumFoundation.rect(`${key}:surface`, 0, 0, w, h, 12, p.raised, p.border, 1),
        column({
          key: `${key}:body`,
          style: { width: 'fill', height: 'fill', paddingLeft: 28, paddingRight: 28,
            paddingTop: 23, paddingBottom: 22, gap: 8, alignItems: 'stretch' },
        }, [
          baseText(`${key}:heading`, ui.str(props.title, 'Project settings'), {
            size: 23, strong: true, color: p.text, height: 40, style: { flexShrink: 0 },
          }),
          baseText(`${key}:description`, ui.str(props.description, 'Configure your project.'), {
            size: 16, color: p.muted, wrap: true, maxLines: 2, height: 52, style: { flexShrink: 0 },
          }),
          ui.shape({ key: `${key}:rule`, shape: 'rect', interactive: false, pointerEvents: 'none',
            style: { width: 'fill', height: 1, flexShrink: 0 }, fill: p.border }),
          baseText(`${key}:content-title`, ui.str(props.contentTitle, 'Cloud sync'), {
            size: 18, strong: true, color: p.text, height: 28, style: { flexShrink: 0 },
          }),
          baseText(`${key}:content`, ui.str(props.content, 'Your settings will be saved for this project.'), {
            size: 16, color: p.muted, wrap: true, maxLines: 2, height: 48, style: { flexShrink: 0 },
          }),
          ui.spacer({ key: `${key}:spacer`, interactive: false, pointerEvents: 'none', style: { flexGrow: 1, minHeight: 0 } }),
          row({ key: `${key}:actions`, style: { width: 'fill', height: 40, gap: 10,
            justifyContent: compact ? 'center' : 'end', alignItems: 'center' },
          interactive: false, pointerEvents: 'none', children: actionNodes }),
        ]),
      ],
    });
  }
}
