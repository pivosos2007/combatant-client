/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractActionComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { SpectrumFoundation } from './foundation.js';
import { kitMotions } from '../../common/base.js';

export class SpectrumToggleButton extends AbstractActionComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:toggle-button');
    const p = SpectrumFoundation.colors(props.colors);
    const sizes = { XS: 24, S: 32, M: 40, L: 48, XL: 56 };
    const height = sizes[ui.str(props.size, 'M').toUpperCase()] || sizes.M;
    const label = ui.str(props.label, 'Toggle');
    const width = Math.max(height, ui.num(props.width, 132));
    const disabled = props.disabled === true;
    const selected = props.selected === true;
    const quiet = props.quiet === true;
    const emphasized = props.emphasized === true;
    const connected = props.connected === true;
    const radius = Math.min(10, height * .23);
    const corners = props.corners || ui.corner.all(ui.corner.rounded(radius));
    const baseSurface = disabled ? p.disabledSurface : quiet ? '#00000000' : p.surface;
    const selectedSurface = disabled ? p.disabledSurface : emphasized ? p.accent : p.selected;
    const baseBorder = disabled ? p.disabled : quiet ? '#00000000' : p.border;
    const selectedBorder = disabled ? p.disabled : emphasized ? p.accent : p.controlMuted;
    const foreground = disabled ? p.disabled : p.text;
    return ui.button({
      key, style: ui.absolute(0, 0, width, height, { cursor: SpectrumFoundation.cursor(disabled) }),
      interactive: true, disabled, stateValues: { selected, disabled },
      stateMotions: {
        hover: kitMotions.hover, press: kitMotions.press, focus: { durationMs: 110, easing: 'ease-out-cubic' },
        selected: kitMotions.selected,
      },
      ...(disabled || typeof props.onClick !== 'string' || !props.onClick.trim()
        ? {} : { onClick: props.onClick }),
      children: [
        ui.shape({
          key: `${key}:surface`, shape: 'box', style: ui.absolute(0, 0, width, height),
          corners, fill: baseSurface, stroke: connected ? undefined : baseBorder,
          strokeWidth: connected ? 0 : 1, interactive: false, stateSource: 'parent',
          fillReactive: { base: baseSurface, mix: selectedSurface, mixTerms: disabled ? {} : { selected: 1 } },
          strokeReactive: { base: baseBorder, mix: selectedBorder, mixTerms: disabled ? {} : { selected: 1 } },
        }),
        ui.shape({
          key: `${key}:hover`, shape: 'box', style: ui.absolute(0, 0, width, height),
          corners, fill: '#00000000', interactive: false, stateSource: 'parent',
          fillReactive: { base: p.text, alphaBase: 0, alphaTerms: disabled ? {} : { hover: .065, press: .12 } },
        }),
        SpectrumFoundation.text(`${key}:label`, label, 10, 0, Math.max(8, width - 20), height, {
          size: height < 33 ? 14 : 16, color: foreground, strong: selected, align: 'center',
          ...(emphasized && !disabled ? {
            colorReactive: { base: p.text, mix: p.onAccent, mixTerms: { selected: 1 } },
          } : {}),
        }),
        ui.shape({
          key: `${key}:focus`, shape: 'box', style: ui.absolute(-2, -2, width + 4, height + 4),
          corners: ui.corner.all(ui.corner.rounded(radius + 2)), fill: '#00000000',
          stroke: p.focus, strokeWidth: 2, interactive: false, stateSource: 'parent',
          strokeReactive: { base: p.focus, alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 1 } },
        }),
      ],
    });
  }
}
