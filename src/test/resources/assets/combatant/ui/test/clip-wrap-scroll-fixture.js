/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from '../api/ui.js';
import { layout } from '../api/layout.js';

const ITEMS = Object.freeze(['a', 'b', 'c', 'd', 'e']);

/**
 * Shared A2.3 authoring fixture for Node and Javet. The logical tree is identical at
 * scales 1, 1.25 and 2; scale is recorded only as metadata for the native boundary.
 */
export function render(ctx) {
  const scale = ctx && ctx.props && typeof ctx.props.scale === 'number' ? ctx.props.scale : 1;
  const wrapped = layout.flow({
    direction: 'row',
    wrap: 'wrap',
    gap: 4,
    lineGap: 2,
    align: 'start',
    justify: 'start',
    alignContent: 'start',
  });
  const scroll = wrapped(ui.scroll({
    key: 'scroll',
    style: {
      position: 'absolute',
      left: 0,
      top: 0,
      width: 76,
      height: 32,
      overflow: 'scroll-y',
      clip: true,
    },
  }, ...ITEMS.map(name => ui.shape({
    key: `item:${name}`,
    intrinsicWidth: 32,
    intrinsicHeight: 12,
  }))));
  const hidden = ui.stack({
    key: 'hidden',
    style: {
      position: 'absolute',
      left: 4,
      top: 4,
      width: 76,
      height: 32,
      overflow: 'hidden',
      clip: true,
    },
    children: [
      scroll,
      ui.box({
        key: 'empty-rect',
        style: {
          position: 'absolute',
          left: 120,
          top: 80,
          width: 18,
          height: 10,
        },
      }),
    ],
  });
  const clip = ui.clip({ key: 'clip', x: 12, y: 8, w: 96, h: 48, children: [hidden] });
  const sibling = ui.panel({
    key: 'sibling',
    style: {
      position: 'absolute',
      left: 116,
      top: 8,
      width: 40,
      height: 24,
      backgroundColor: '#FF22AA44',
    },
  });
  return ui.stack({
    key: 'root',
    style: { width: 168, height: 64 },
    meta: { scale, scene: 'clip-wrap-scroll' },
    children: [clip, sibling],
  });
}
