/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { icon as baseIcon, kitMotions, text as baseText } from '../../common/base.js';

export class SpectrumActionButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:action');
    const p = SpectrumFoundation.colors(props.colors);
    const requestedSize = ui.str(props.size, 'M').toUpperCase();
    const heights = { XS: 24, S: 32, M: 36, L: 44, XL: 52 };
    const height = Math.max(24, ui.num(props.height, heights[requestedSize] || heights.M));
    const width = Math.max(height, ui.num(props.width, 126));
    const radius = Math.max(0, ui.num(props.radius, 8));
    const selected = props.selected === true;
    const disabled = props.disabled === true;
    const quiet = props.quiet === true;
    const emphasized = props.emphasized === true;
    const connected = props.connected === true;
    const corners = props.corners || ui.corner.all(radius ? ui.corner.rounded(radius) : ui.corner.square());
    const surface = disabled ? (quiet ? '#00000000' : p.disabledSurface)
      : selected ? (emphasized ? p.accent : p.selected) : quiet ? '#00000000' : p.surface;
    const icon = ui.str(props.icon, '');
    const label = ui.str(props.label, '');
    const iconSize = Math.min(20, height - 10);
    const foreground = disabled ? p.disabled
      : selected && emphasized ? p.onAccent : p.text;
    const iconOnly = icon.length > 0 && label.length === 0;
    const children = [
      ui.shape({
        key: `${key}:surface`, shape: 'box', style: ui.absolute(0, 0, width, height),
        corners, fill: surface, stroke: quiet || connected ? undefined
          : disabled ? p.disabled : p.border, strokeWidth: quiet || connected ? 0 : 1, interactive: false,
        pointerEvents: 'none',
      }),
      ui.shape({
        key: `${key}:hover`, shape: 'box', style: ui.absolute(0, 0, width, height),
        corners, fill: '#00000000', interactive: false, pointerEvents: 'none', stateSource: 'parent',
        fillReactive: { base: p.text, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .08, press: .13 } },
      }),
      ...(icon ? [baseIcon(`${key}:icon`, icon, { tint: foreground, width: iconSize, height: iconSize })] : []),
      ...(label ? [baseText(`${key}:label`, label, {
        fontFamily: 'SourceSans3', size: ui.num(props.fontSize, 15), strong: selected,
        color: foreground, align: 'center',
        style: { flexGrow: iconOnly ? 0 : 1, flexShrink: 1, minWidth: 0, textAlign: 'center' },
      })] : []),
    ];
    return ui.button({
      key,
      style: {
        width, height, flexShrink: 0, display: 'flex', flexDirection: 'row',
        alignItems: 'center', justifyContent: 'center',
        gap: icon && label ? 6 : 0,
        paddingLeft: iconOnly ? 0 : (icon ? 10 : 8),
        paddingRight: iconOnly ? 0 : 10,
        cursor: SpectrumFoundation.cursor(disabled),
      },
      interactive: true, disabled, stateValues: { selected, disabled },
      stateMotions: {
        hover: kitMotions.hover, press: kitMotions.press, focus: kitMotions.focus,
        selected: kitMotions.selected,
      },
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim()
        ? {} : { onClick: props.onClick }),
      children,
    });
  }
}
