/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, captureOwnedChildren, validateOwnedShell, validateOwnedDecoration } from './control.js';
import { presentation } from './presentation.js';

const Panel = presentation.definePanel('message:content', {
  styles: { root: { minWidth: 0, flexShrink: 1 }, header: { width: 'fill' },
    heading: { width: 'fill', minWidth: 0 }, body: { width: 'fill', minWidth: 0 },
    footer: { width: 'fill' } },
});
const FIELDS = new Set(['key', 'width', 'height', 'direction', 'flowStyle', 'contentStyle',
  'mediaStyle', 'regionStyles', 'background', 'media', 'heading', 'body', 'actions']);

function extent(value) {
  if (typeof value !== 'number' || value <= 0 || !Number.isFinite(Math.fround(value)) || Math.fround(value) <= 0) {
    throw new TypeError('Message requires positive finite native dimensions.');
  }
  return Math.fround(value);
}

/** Shared presentation only. Decoration cannot own input; actions are independent
 * native controls. The outer raw key lets callers allocate this surface without
 * overriding the internal flow. No notification queue, timer or portal lifecycle. */
function surface(options) {
  if (!options || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Message options must be a plain object.');
  }
  for (const key of Reflect.ownKeys(options)) if (!FIELDS.has(key)) throw new TypeError('Unknown message option.');
  const { key, direction = 'column', flowStyle, contentStyle, mediaStyle, regionStyles,
    background, media, heading, body, actions } = options;
  if (typeof key !== 'string' || !key.trim()) throw new TypeError('Message requires a stable root key.');
  if (direction !== 'row' && direction !== 'column') throw new TypeError('Invalid message direction.');
  const width = extent(options.width), height = extent(options.height);
  const children = [];
  const decoration = [];
  if (background != null) children.push(control.decoration(ui.stack({ key: 'background',
    style: ui.absolute(0, 0, width, height), interactive: false, children: background })));
  if (children.length) decoration.push(children[0]);
  const flow = [];
  if (media != null) flow.push(control.decoration(ui.stack({ key: 'media',
    style: ui.style(mediaStyle, { flexShrink: 0 }), interactive: false, children: media })));
  if (flow.length) decoration.push(flow[0]);
  const passiveBody = body == null ? undefined : control.decoration(ui.column({ key: 'text',
    style: { width: 'fill' }, interactive: false, children: body }));
  flow.push(Panel({ key: 'content', style: ui.style(direction === 'row'
    ? { flexBasis: 0, flexGrow: 1, minWidth: 0 } : { width: 'fill' }, contentStyle),
    regionStyles, slots: { heading, footer: actions }, children: passiveBody }));
  const panel = flow[flow.length - 1];
  for (const region of panel.children) if (region.key !== 'footer') decoration.push(region);
  children.push(ui.panel({ key: 'flow', style: ui.style(flowStyle,
    { display: 'flex', flexDirection: direction, width: 'fill', height: 'fill' }),
    interactive: false, pointerEvents: 'none', children: flow }));
  const root = ui.stack({ key, style: { width, height }, interactive: false, pointerEvents: 'none', children });
  const flowRoot = root.children[root.children.length - 1];
  const shells = [flowRoot, panel, ...panel.children.filter(region => region.key === 'footer')]
    .map(node => [node, captureOwnedChildren(node.children)]);
  return guardComponentRoot(root, (node, expected) => {
    validateOwnedShell(node, expected.root);
    for (const [shell, owned] of expected.shells) validateOwnedShell(shell, owned);
    for (const region of expected.decoration) validateOwnedDecoration(region);
  }, { root: captureOwnedChildren(root.children), shells, decoration });
}

export const message = Object.freeze({ surface });
