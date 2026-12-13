/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../../../ui.js';
import { collection } from '../../../collection.js';
import { SpectrumSemanticButton } from './button.js';

export function messageText(key, text, { size, color, height, strong = false,
  align = 'left', lines = 2, style } = {}) {
  return ui.text({ key, text: String(text ?? ''), interactive: false, verticalAlign: 'top',
    class: strong ? 'font-SourceSans3-semibold' : 'font-SourceSans3',
    style: ui.style({ width: 'fill', height, fontSize: size, lineHeight: size + 6,
      color, textAlign: align, whiteSpace: 'normal', overflowWrap: 'break-word', maxLines: lines }, style) });
}

const Actions = collection.keyed('spectrum2:message-actions', item => item.id, (item, key, ctx) => {
  return SpectrumSemanticButton({ key: 'action', label: item.label, variant: item.variant ?? 'secondary',
    width: ctx.buttonWidth, size: ctx.size, colors: ctx.colors,
    disabled: ctx.blocked || !!item.disabled || !!item.readOnly, reducedMotion: ctx.reducedMotion,
    onClick: item.onClick });
});

/** Fixed action buttons use a native row or column; no overlapping hit geometry.
 * The caller supplies available width and reserves the returned height. */
export function messageActions(items, { width, size = 'M', colors, disabled = false,
  readOnly = false, reducedMotion = false, center = false }) {
  if (!Array.isArray(items)) throw new TypeError('Message actions must be an array.');
  if (!Number.isFinite(width) || width < 80) throw new TypeError('Message action width is too small.');
  if (!items.length) return { node: undefined, height: 0 };
  for (const item of items) {
    if (!item || typeof item !== 'object' || !collection.isKey(item.id) ||
        typeof item.onClick !== 'string' || !item.onClick.trim()) throw new TypeError('Invalid message action.');
  }
  const gap = 10, buttonHeight = size === 'S' ? 32 : 40;
  const vertical = items.length * 80 + (items.length - 1) * gap > width;
  const buttonWidth = vertical ? width : Math.floor((width - (items.length - 1) * gap) / items.length);
  const height = vertical ? items.length * buttonHeight + (items.length - 1) * gap : buttonHeight;
  const children = Actions(items, { buttonWidth, size, colors, blocked: disabled || readOnly, reducedMotion });
  const node = ui.panel({ key: 'actions',
    style: { display: 'flex', flexDirection: vertical ? 'column' : 'row',
      width: 'fill', height, gap, alignItems: 'center', justifyContent: center && !vertical ? 'center' : 'start' },
    interactive: false, pointerEvents: 'none', children });
  return { node, height };
}
