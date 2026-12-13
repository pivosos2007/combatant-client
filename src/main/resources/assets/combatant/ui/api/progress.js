/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, guardComponentRoot } from './ui.js';
import { control, validateOwnedDecoration } from './control.js';
import { range } from './range.js';
import { color } from './paint.js';

function keyOf(key) {
  if (typeof key !== 'string' || !key.trim()) throw new TypeError('Progress requires a stable key.');
  return key;
}

function extent(value, name, allowZero = false) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded) || value < 0 || (!allowZero && rounded <= 0)) {
    throw new TypeError(`Invalid progress ${name}.`);
  }
  return rounded || 0;
}

function unit(value) {
  if (typeof value !== 'number' || !Number.isFinite(value) || value < 0 || value > 1) {
    throw new TypeError('Expected a normalized progress fraction in [0, 1].');
  }
  return value || 0;
}

/** A null value means indeterminate, not zero or completion. No model writes. */
function project(value, min = 0, max = 100) {
  if (value === null) {
    range.project(min, min, max); // Validate the same bounds even without a value.
    return Object.freeze({ mode: 'indeterminate', value: null, fraction: null });
  }
  const projection = range.project(value, min, max);
  return Object.freeze({ mode: 'determinate', ...projection });
}

function passive(node) {
  const result = control.decoration(node);
  return guardComponentRoot(result, validateOwnedDecoration, undefined);
}

/** Passive fixed allocation containing a native flow or stack. The outer placement
 * root may be allocated by the caller without replacing the internal flow. */
function surface({ key, width, height, direction = 'stack', gap = 0, children }) {
  keyOf(key);
  width = extent(width, 'width');
  height = extent(height, 'height');
  gap = extent(gap, 'gap', true);
  if (direction !== 'stack' && direction !== 'row' && direction !== 'column') {
    throw new TypeError('Invalid progress surface direction.');
  }
  const content = direction === 'stack' ? children : ui.panel({ key: 'flow',
    style: { display: 'flex', flexDirection: direction, width: 'fill', height: 'fill', gap },
    interactive: false, children });
  return passive(ui.stack({ key, style: { width, height }, interactive: false, children: content }));
}

/** A supplied segment is a detached, owner-sampled normalized interval. Neither
 * this function nor radial() advances time or creates a playback owner. */
function linear({ key, width, height, fraction, track, fill, segment }) {
  keyOf(key);
  width = extent(width, 'width');
  height = extent(height, 'height');
  let start = 0, end;
  if (fraction === null) {
    start = unit(segment === undefined ? 0 : segment.start);
    end = unit(segment === undefined ? 0.25 : segment.end);
    if (start > end) throw new RangeError('Reversed progress segment.');
  } else {
    if (segment !== undefined) throw new TypeError('Determinate progress cannot have an indeterminate segment.');
    end = unit(fraction);
  }
  const shape = (suffix, x, w, paint) => ui.roundedRect({ key: key + ':' + suffix,
    x, y: 0, w, h: height, radius: height / 2, fill: color.normalize(paint), interactive: false });
  // Retain the zero-width value node. Native shape rendering skips empty bounds.
  return surface({ key, width, height, children: [shape('track', 0, width, track),
    shape('fill', width * start, width * (end - start), fill)] });
}

/** Native arc paint. Preserve :track/:value identities across zero and mode changes. */
function radial({ key, size, thickness, fraction, track, fill, sample }) {
  keyOf(key);
  size = extent(size, 'size');
  thickness = extent(thickness, 'thickness');
  if (thickness >= size) throw new RangeError('Progress thickness must be smaller than its size.');
  let start = -90, sweep;
  if (fraction === null) {
    start = sample === undefined ? -90 : sample.startAngle;
    sweep = sample === undefined ? 78 : sample.sweepAngle;
    if (typeof start !== 'number' || !Number.isFinite(start) || Math.abs(start) > 360 ||
        typeof sweep !== 'number' || !Number.isFinite(sweep) || sweep < 0 || sweep > 360) {
      throw new TypeError('Invalid owner-sampled progress arc.');
    }
  } else {
    if (sample !== undefined) throw new TypeError('Determinate progress cannot have an indeterminate sample.');
    sweep = unit(fraction) * 360;
  }
  const valuePaint = color.normalize(fill);
  const arc = (suffix, begin, end, paint) => ui.shape({ key: key + ':' + suffix, shape: 'arc',
    style: ui.absolute(0, 0, size, size), thickness, radius: (size - thickness) / 2,
    startAngle: begin, endAngle: end, stroke: paint, fill: '#00000000', interactive: false });
  // Do not assume the native arc kernel interprets equal angles as an empty arc.
  return surface({ key, width: size, height: size, children: [arc('track', 0, 360, color.normalize(track)),
    arc('value', start, start + sweep, Math.fround(start) === Math.fround(start + sweep) ? '#00000000' : valuePaint)] });
}

export const progress = Object.freeze({ project, surface, linear, radial });
