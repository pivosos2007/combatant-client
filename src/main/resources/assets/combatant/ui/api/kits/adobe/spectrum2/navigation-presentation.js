/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from '../../../ui.js';
import { control, captureOwnedChildren, validateOwnedShell, validateOwnedDecoration, revalidateOwnedComponent } from '../../../control.js';
import { interaction } from '../../../interaction.js';
import { SpectrumFoundation } from './foundation.js';

const headerMotion = interaction.motionProfile({ motions: {
  hover: { durationMs: 130 }, press: { durationMs: 85 }, focusVisible: { durationMs: 100 },
}, signals: ['disabled', 'selected', 'expanded'] });
const tabMotion = interaction.motionProfile({ motions: {
  selected: { durationMs: 180 }, hover: { durationMs: 140 },
}, signals: ['disabled', 'selected'] });

export const flatQuad = (key, x, y, w, h, fill, extra = {}) => ui.shape({
  key, shape: 'rect', style: ui.absolute(x, y, w, h), fill, interactive: false, ...extra,
});

// Compatibility roots keep raw native keys until the dev host routes through
// semantic component receipts. They share owner-projected state and motions.
export function navigationButton({ key, style, entry, children, expanded = false, reducedMotion = false }) {
  const stateValues = Object.freeze(expanded ? { selected: entry.selected, expanded: entry.open, disabled: entry.blocked }
    : { selected: entry.selected, disabled: entry.blocked });
  const node = ui.modify(ui.button({ key, style: { ...style, cursor: SpectrumFoundation.cursor(entry.blocked) },
    interactive: true, disabled: entry.blocked, stateValues,
    ...(entry.action === null ? {} : { onClick: entry.action }),
    children: children.map(control.decoration) }), (expanded ? headerMotion : tabMotion)(reducedMotion));
  return guardComponentRoot(node, (next, expected) => {
    if (next.props.interactive !== true || next.props.disabled !== expected.disabled ||
        (next.props.pointerEvents != null && next.props.pointerEvents !== 'auto') ||
        (next.props.stateSource !== undefined && next.props.stateSource !== 'self') ||
        next.props.stateValues !== expected.state || next.props.stateMotions !== expected.motions ||
        next.events.click !== expected.action || Object.keys(next.events).length !== (expected.action === undefined ? 0 : 1)) {
      throw new TypeError('Navigation modifier cannot change header activation.');
    }
    for (const child of next.children) validateOwnedDecoration(child);
  }, { disabled: entry.blocked, state: node.props.stateValues, motions: node.props.stateMotions,
    action: node.events.click });
}

/** A common flat header; the retained Accordion keeps both chevron keys for its
 * existing native geometry/paint patch. Disclosure uses the same presentation. */
export function expansionHeader({ key, decorationKey = key, entry, title, titleSize, width, height,
  y = 0, palette: p, retained = false, reducedMotion }) {
  const disabled = entry.blocked, progress = entry.progress;
  const children = [flatQuad(`${decorationKey}:hover`, 0, 0, width, height, '#00000000', {
    stateSource: 'parent', fillReactive: { base: p.text, alphaBase: 0,
      alphaTerms: disabled ? {} : { hover: .055, press: .09 } },
  }), ...[[1, 1, width - 2, 2], [1, height - 3, width - 2, 2], [1, 3, 2, height - 6],
    [width - 3, 3, 2, height - 6]].map(([x, yy, w, h], i) =>
    flatQuad(`${decorationKey}:focus:${i}`, x, yy, w, h, '#00000000', { stateSource: 'parent',
      fillReactive: { base: p.focus, alphaBase: 0, alphaTerms: disabled ? {} : { focusVisible: 1 } } })),
    SpectrumFoundation.text(`${decorationKey}:${retained ? 'title' : 'heading'}`, title,
      retained ? 15 : 12, 0, width - (retained ? 63 : 56), height,
      { size: titleSize, strong: true, color: disabled ? p.disabled : p.text, wrap: retained, maxLines: 2 })];
  const chevron = (suffix, asset, alpha) => ui.svg({ key: `${decorationKey}:${suffix}`, asset,
    tint: SpectrumFoundation.withOpacity(disabled ? p.disabled : p.muted, alpha), interactive: false,
    style: ui.absolute(width - (retained ? 36 : 31), (height - 18) / 2, 18, 18) });
  if (retained) children.push(chevron('chevron:right', 'chevron-right', 1 - progress),
    chevron('chevron:down', 'chevron-down', progress));
  else children.push(chevron('chevron', entry.open ? 'chevron-down' : 'chevron-right', 1));
  return navigationButton({ key, style: ui.absolute(0, y, width, height), entry, children, expanded: true, reducedMotion });
}

/** Shell decoration may be styled but not turned into another activation owner.
 * Independent open content is explicitly excluded from header ownership. */
export function navigationShell(root, headers, decorations, shells = []) {
  const guard = (node, expected) => {
    validateOwnedShell(node, expected.children);
    for (const shell of expected.inner) validateOwnedShell(shell.node, shell.children);
    for (const header of expected.headers) revalidateOwnedComponent(header);
    for (const decoration of expected.decorations) validateOwnedDecoration(decoration);
  };
  const inner = shells.map(node => ({ node, children: captureOwnedChildren(node.children) }));
  return guardComponentRoot(root, guard, { children: captureOwnedChildren(root.children), inner, headers, decorations });
}
