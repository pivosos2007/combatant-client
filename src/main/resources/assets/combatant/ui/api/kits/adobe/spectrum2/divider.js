/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { panel } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';

/**
 * Non-interactive separator using shared semantic tokens. Dimensions are the
 * supplied allocation; the line is the only child and participates in normal flow.
 */
export class SpectrumDivider extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:divider'), p = SpectrumFoundation.colors(props.colors);
    const vertical = props.orientation === 'vertical';
    const size = ui.str(props.size, 'S').toUpperCase();
    const thickness = ({ S: 1, M: 2, L: 4 })[size] ?? 1;
    const width = vertical ? thickness : Math.max(1, ui.num(props.width, 220));
    const height = vertical ? Math.max(1, ui.num(props.height, 90)) : thickness;
    const color = props.staticColor === 'white' ? '#FFFFFFFF'
      : props.staticColor === 'black' ? '#FF000000' : p.border;
    return panel({ key, style: { width, height }, interactive: false, pointerEvents: 'none' }, [
      ui.shape({ key: `${key}:line`, shape: 'rect',
        style: { width: 'fill', height: 'fill' }, fill: color, interactive: false,
        pointerEvents: 'none' }),
    ]);
  }
}
