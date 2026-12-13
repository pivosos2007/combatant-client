/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../../ui.js';
import { presentation } from '../../../presentation.js';

const Label = presentation.defineLabel('spectrum2:label', {
  styles: {
    content: { flexShrink: 1, minWidth: 0, overflow: 'hidden', clip: true },
    leading: { flexShrink: 0 },
    trailing: { flexShrink: 0 },
  },
});

export function labelText(key, text, { size, color, strong = false, align = 'left', height, fill = false }) {
  return ui.text({ key, text, verticalAlign: 'center', interactive: false,
    class: strong ? 'font-SourceSans3-semibold' : 'font-SourceSans3',
    style: { fontSize: size, lineHeight: size + 6, color, textAlign: align,
      whiteSpace: 'nowrap', textOverflow: 'clip', height, ...(fill ? { width: 'fill' } : {}) } });
}

/** Preserve the public kit placement root; the inner label owns its flow and paint.
 * External placement may replace the outer style, including in the dev gallery. */
export function labelSurface(key, style, children, slots, regionStyles) {
  const { width, height, minWidth } = style;
  const label = Label({ key: 'label', style: { ...style,
    width: typeof width === 'number' ? 'fill' : width }, children, slots, regionStyles });
  return ui.stack({ key, style: { width, height, minWidth }, interactive: false,
    pointerEvents: 'none', children: [label] });
}
