/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

/* Dev Cult UI toast stack overlay. Ordered entries arrive from the host's
 * notification collector; native layered layout owns overlap, expansion and ordering. */
import { CultHaloToast } from '../common/cult.js';
import { depthStack } from '../../depth-stack.js';

export function renderCultOverlay(data, viewport) {
  const entries = Array.isArray(data?.notifications) ? data.notifications : [];
  if (entries.length === 0) return null;
  const vw = Math.max(1, ui.num(viewport?.vw, 1280));
  const width = Math.min(360, Math.max(220, vw - 48));
  const expanded = data.notificationsExpanded === true;
  const valid = entries.filter(entry => entry && typeof entry === 'object' && String(entry.id ?? ''));
  const children = [];
  for (const entry of valid) {
    const id = String(entry.id ?? '');
    const rim = typeof entry.rim === 'string' ? entry.rim : 'default';
    const close = entry.closeButton === true;
    const progress = entry.progress === 0 ? 0 : 1;
    const phase = 0.22 + ((Number(id) || 0) % 7) * 0.09;
    children.push({
      node: CultHaloToast.render({
        key: `cult:toast:${id}`, width,
        title: entry.title === undefined ? 'Toast' : String(entry.title),
        description: entry.description === undefined ? undefined : String(entry.description),
        rim, phase, shadow: false,
        onDismiss: close ? `lab:cult:toast:dismiss:${id}` : undefined,
      }),
      progress,
    });
  }
  if (children.length === 0) return null;
  return depthStack.create({
    key: 'cult:toasts',
    style: { position: 'absolute', right: 24, bottom: 24, width },
    gap: 12, peek: 44, cornerRadius: 16,
    expanded,
    durationMs: 200, easing: 'ease-out-cubic',
    children,
  });
}
