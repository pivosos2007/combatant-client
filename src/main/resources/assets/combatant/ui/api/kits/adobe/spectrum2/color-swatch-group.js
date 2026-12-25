/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractSurfaceComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { layout } from '../../../layout.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumColorSwatch } from './color-swatch.js';
import { cellNode } from '../../common/base.js';

function tracks(count, value, gap) {
  const result = [];
  for (let i = 0; i < count; i++) {
    if (i && gap > 0) result.push(layout.track.fixed(gap));
    result.push(value);
  }
  return result;
}

/**
 * Keyed swatch collection on a native grid. Swatch geometry, rounding and tone
 * belong to SpectrumColorSwatch; this group owns only cell allocation and spacing.
 */
export class SpectrumColorSwatchGroup extends AbstractSurfaceComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:swatch-group');
    const width = Math.max(48, ui.num(props.width, 340));
    const gap = ({ compact: 2, regular: 8, spacious: 16 })[props.density] ?? 8;
    const items = Array.isArray(props.items) ? props.items : [];
    const { width: sw, height: sh } = SpectrumColorSwatch.dimensions(props);
    const columns = Math.max(1, Math.floor((width + gap) / (sw + gap)));
    const rows = items.length ? Math.ceil(items.length / columns) : 0;
    const children = items.map((item, i) => {
      const id = ui.str(item.id, `swatch-${i}`);
      const node = SpectrumColorSwatch.render({ key: `${key}:${id}`, size: props.size,
        shape: props.shape, rounding: props.rounding, color: item.color,
        selected: !!item.selected, disabled: !!item.disabled, onClick: item.onClick });
      return cellNode(node, {
        gridRow: Math.floor(i / columns) * (gap > 0 ? 2 : 1),
        gridColumn: (i % columns) * (gap > 0 ? 2 : 1),
        cursor: SpectrumFoundation.cursor(!!item.disabled) });
    });
    const height = rows ? rows * sh + (rows - 1) * gap : 0;
    if (!children.length) {
      return ui.panel({ key, style: { width, height: 0 }, interactive: false,
        pointerEvents: 'none', children: [] });
    }
    const grid = ui.panel({ key, style: { width, height }, interactive: false,
      pointerEvents: 'none', children });
    return ui.modify(grid, layout.grid({
      columns: tracks(columns, layout.track.fixed(sw), gap),
      rows: tracks(rows, layout.track.fixed(sh), gap), gap: 0,
    }));
  }
}
