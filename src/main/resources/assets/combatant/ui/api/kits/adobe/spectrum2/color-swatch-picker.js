/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { AbstractFieldComponent } from '../../common/abstract.js';

import { ui } from '../../../ui.js';
import { column, text as baseText } from '../../common/base.js';
import { SpectrumFoundation } from './foundation.js';
import { SpectrumColorSwatchGroup } from './color-swatch-group.js';

/**
 * Controlled preset palette composed from the shared swatch group. Preset order
 * and the selected id are authoritative host inputs; no local selection state exists.
 */
export class SpectrumColorSwatchPicker extends AbstractFieldComponent {
  static render(props = {}) {
    const key = ui.str(props.key, 's2:swatch-picker'), p = SpectrumFoundation.colors(props.colors);
    const width = Math.max(144, ui.num(props.width, 344));
    const items = (Array.isArray(props.items) ? props.items : []).map((item, i) => ({
      ...item, selected: String(item.id) === String(props.selectedId),
      onClick: item.disabled ? '' : ui.str(item.onClick, ui.str(props.actionPrefix, '') + item.id),
    }));
    const content = SpectrumColorSwatchGroup.render({ key: `${key}:items`, width,
      size: props.size || 'M', density: props.density || 'regular',
      rounding: props.rounding || 'default', items });
    const gap = props.density === 'compact' ? 2 : props.density === 'spacious' ? 16 : 8;
    const side = ({ XS: 24, S: 32, M: 40, L: 48 })[ui.str(props.size, 'M')] || 40;
    const cols = Math.max(1, Math.floor((width + gap) / (side + gap)));
    const count = items.length ? Math.ceil(items.length / cols) : 0;
    const height = 32 + count * side + Math.max(0, count - 1) * gap;
    return column({ key, style: { width, height, gap: 7, alignItems: 'stretch' } }, [
      baseText(`${key}:label`, ui.str(props.label, 'Preset colors'), { fontFamily: 'SourceSans3',
        size: 16, strong: true, color: p.text, height: 25 }),
      content,
    ]);
  }
}
