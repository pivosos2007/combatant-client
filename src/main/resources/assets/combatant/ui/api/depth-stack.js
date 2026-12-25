/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';
import { normalizeInteractionMotion } from './interaction.js';

const MAX_ITEMS = 64;
const DEPTH_SCALE_STEP = 0.04;
const MIN_DEPTH_SCALE = 0.72;
// Authored layer scale floor; the retained depthScale signal blends it toward 1.
const DEPTH_SCALE_FLOOR = 0.5;
const own = (value, key) => Object.prototype.hasOwnProperty.call(value, key);

function depthScale(depth, expanded) {
  const collapsed = Math.max(MIN_DEPTH_SCALE, 1 - depth * DEPTH_SCALE_STEP);
  return collapsed + (1 - collapsed) * expanded;
}

function depthScaleSignal(depth, expanded) {
  return (depthScale(depth, expanded) - DEPTH_SCALE_FLOOR) / (1 - DEPTH_SCALE_FLOOR);
}

function plainRecord(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  const prototype = Object.getPrototypeOf(value);
  if (prototype !== Object.prototype && prototype !== null) {
    throw new TypeError(`${label} must be a plain record.`);
  }
  return value;
}

function nonblank(value, label) {
  if (typeof value !== 'string' || !value.trim()) throw new TypeError(`${label} must be a nonblank string.`);
  return value;
}

function extent(value, label, fallback) {
  if (value === undefined) return fallback;
  if (typeof value !== 'number' || !Number.isFinite(value) || value < 0 || !Number.isFinite(Math.fround(value))) {
    throw new TypeError(`${label} must be a nonnegative finite native float.`);
  }
  return value === 0 ? 0 : value;
}

function fraction(value, label, fallback) {
  if (value === undefined) return fallback;
  if (typeof value === 'boolean') return value ? 1 : 0;
  if (typeof value !== 'number' || !Number.isFinite(value) || value < 0 || value > 1) {
    throw new TypeError(`${label} must be a boolean or finite number in [0, 1].`);
  }
  return value === 0 ? 0 : value;
}

function itemKey(stackKey, childKey) {
  return `${nonblank(stackKey, 'Depth stack key')}:item:${nonblank(childKey, 'Depth stack item key')}`;
}

function readItem(entry, index) {
  if (entry === null || typeof entry !== 'object' || Array.isArray(entry)) {
    throw new TypeError(`Depth stack item ${index} must be a normalized node or { node, progress } record.`);
  }
  let node = entry;
  let progress = 1;
  if (!own(entry, 'type')) {
    plainRecord(entry, `Depth stack item ${index}`);
    for (const key of Object.keys(entry)) {
      if (key !== 'node' && key !== 'progress') {
        throw new TypeError(`Unknown depth stack item field: ${key}`);
      }
    }
    node = entry.node;
    if (entry.progress !== undefined) progress = fraction(entry.progress, `Depth stack item ${index} progress`, 1);
  }
  if (node === null || typeof node !== 'object' || Array.isArray(node) || typeof node.type !== 'string') {
    throw new TypeError(`Depth stack item ${index} node must be a normalized node.`);
  }
  const key = nonblank(node.key, `Depth stack item ${index} key`);
  return Object.freeze({ node, key, progress });
}

/**
 * Native layered stack authoring. Children are ordered back-to-front; the last child is
 * the front card. Every child is an explicit retained layer with a monotonic sibling
 * z-order and batch barrier, keeping each card's opaque surface and content isolated;
 * the assigned z-order lets the front card's opaque surface cover the lower bodies of
 * deeper cards while leaving their `peek` headers visible above it. Each layer keeps full
 * natural height with no clip and no content fade; its paint-only scale expresses depth
 * while collapsed and interpolates back to 1 when expanded. Layout motion owns the top
 * distance and opacity remains whole-card per item. No script timer or per-frame patch is
 * needed.
 */
export const depthStack = Object.freeze({
  /**
   * Creates a normalized STACK configured for native depth layout.
   * @param {object} props Container key, ordered children, optional style, gap, peek,
   *   expanded, durationMs, easing. Each child may be { node, progress } to control
   *   enter/exit height and opacity through retained native motion.
   * @returns {object} Normalized stack node.
   */
  create(props) {
    plainRecord(props, 'Depth stack props');
    const allowed = new Set([
      'key', 'children', 'style', 'class', 'className', 'gap', 'peek', 'cornerRadius', 'expanded',
      'durationMs', 'easing', 'interactive', 'pointerEvents',
    ]);
    for (const key of Object.keys(props)) {
      if (!allowed.has(key)) throw new TypeError(`Unknown depth stack field: ${key}`);
    }
    const key = nonblank(props.key, 'Depth stack key');
    if (props.style !== undefined) plainRecord(props.style, 'Depth stack style');
    const gap = extent(props.gap, 'Depth stack gap', 12);
    const peek = extent(props.peek, 'Depth stack peek', 12);
    const cornerRadius = extent(props.cornerRadius, 'Depth stack cornerRadius', 0);
    const expanded = fraction(props.expanded, 'Depth stack expanded', 0);
    const motion = normalizeInteractionMotion({
      durationMs: props.durationMs === undefined ? 400 : props.durationMs,
      easing: props.easing === undefined ? 'ease-in-out-cubic' : props.easing,
    }, 'depthStack');
    const entryList = props.children === undefined ? [] : props.children;
    if (!Array.isArray(entryList) || entryList.length > MAX_ITEMS) {
      throw new RangeError(`Depth stack children must be a dense array of at most ${MAX_ITEMS} items.`);
    }
    const entries = [];
    const seen = new Set();
    for (let i = 0; i < entryList.length; i++) {
      const item = readItem(entryList[i], i);
      if (seen.has(item.key)) throw new TypeError(`Duplicate depth stack item key: ${item.key}`);
      seen.add(item.key);
      entries.push(item);
    }
    const items = [];
    for (let i = 0; i < entries.length; i++) {
      const item = entries[i];
      const front = i === entries.length - 1;
      const depth = entries.length - 1 - i;
      const wrapper = ui.panel({
        key: itemKey(key, item.key),
        style: {
          position: 'relative', width: 'fill',
          layer: true, zIndex: i,
          scale: DEPTH_SCALE_FLOOR, transformOriginX: 'center', transformOriginY: 'top',
        },
        scaleTo: 1,
        scaleSignal: 'depthScale',
        interactive: false,
        pointerEvents: 'none',
        disabled: !front && expanded < 0.5,
        stateValues: Object.freeze({
          depthProgress: item.progress,
          depthScale: depthScaleSignal(depth, expanded),
        }),
        stateMotions: Object.freeze({ depthProgress: motion, depthScale: motion }),
        opacityReactive: Object.freeze({
          base: 0,
          terms: Object.freeze({ depthProgress: 1 }),
        }),
        children: [item.node],
      });
      items.push(wrapper);
    }
    return ui.stack({
      key,
      class: props.class,
      className: props.className,
      style: props.style,
      interactive: props.interactive === true,
      pointerEvents: props.pointerEvents === undefined ? 'none' : props.pointerEvents,
      depthStack: true,
      depthGap: gap,
      depthPeek: peek,
      depthCornerRadius: cornerRadius,
      depthDurationMs: motion.durationMs,
      depthEasing: motion.easing,
      stateValues: Object.freeze({ depthExpanded: expanded }),
      stateMotions: Object.freeze({ depthExpanded: motion }),
      children: items,
    });
  },
  /** Exact wrapper key of a depth stack item; useful for retained host patches. */
  itemKey,
});
