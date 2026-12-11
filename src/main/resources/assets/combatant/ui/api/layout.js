/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from './ui.js';

const ITEM_FIELDS = new Set([
  'width', 'height', 'minWidth', 'maxWidth', 'minHeight', 'maxHeight',
  'flexGrow', 'flexShrink',
]);
const FLOW_FIELDS = new Set(['direction', 'gap', 'align', 'justify']);
const SPACING_FIELDS = new Set([
  'padding', 'paddingX', 'paddingY', 'paddingLeft', 'paddingTop', 'paddingRight', 'paddingBottom',
  'margin', 'marginX', 'marginY', 'marginLeft', 'marginTop', 'marginRight', 'marginBottom',
]);
const ANCHOR_FIELDS = ['left', 'top', 'right', 'bottom'];
const POSITION_FIELDS = new Set(['mode', ...ANCHOR_FIELDS]);
const LAYOUT_FIELDS = new Set(['frame', 'flow', 'spacing', 'position', 'viewport']);
const ADAPTIVE_FIELDS = new Set(['minWidth', 'maxWidth', 'minHeight', 'maxHeight', 'layout']);
const FLOW_TYPES = new Set(['root', 'panel', 'row', 'column', 'stack', 'scroll']);
const VIEWPORT_TYPES = new Set(['root', 'panel', 'row', 'column', 'stack', 'vector', 'button', 'canvas', 'scroll']);
const VIEWPORT_MODES = new Set(['visible', 'hidden', 'scroll-x', 'scroll-y', 'scroll']);
const ALIGNMENTS = new Set(['start', 'center', 'end', 'stretch']);
const JUSTIFICATIONS = new Set(['start', 'center', 'end', 'between']);

function record(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new TypeError(`${label} must be an object.`);
  }
  return value;
}

function dimension(value, name) {
  if (typeof value !== 'number' || value < 0 || !Number.isFinite(Math.fround(value))) {
    throw new TypeError(`${name} must be a nonnegative finite native float.`);
  }
  return value === 0 ? 0 : value;
}

function validateRange(style, min, max) {
  const lower = style[min], upper = style[max];
  if (lower !== undefined && lower !== null && upper !== undefined && upper !== null &&
      dimension(lower, min) > dimension(upper, max)) {
    throw new RangeError(`${min} must not exceed ${max}.`);
  }
}

function validateBounds(style) {
  validateRange(style, 'minWidth', 'maxWidth');
  validateRange(style, 'minHeight', 'maxHeight');
}

function readFrame(constraints, style) {
  for (const key of Object.keys(record(constraints, 'Frame constraints'))) {
    if (!ITEM_FIELDS.has(key)) throw new TypeError(`Unknown frame constraint: ${key}`);
    const value = constraints[key];
    if (value !== undefined) style[key] = dimension(value, key);
  }
  return style;
}

function signedDimension(value, name) {
  if (typeof value !== 'number' || !Number.isFinite(Math.fround(value))) {
    throw new TypeError(`${name} must be a finite native float.`);
  }
  return value === 0 ? 0 : value;
}

function spacingLayer(constraints) {
  const layer = {};
  for (const key of Object.keys(record(constraints, 'Spacing constraints'))) {
    if (!SPACING_FIELDS.has(key)) throw new TypeError(`Unknown spacing constraint: ${key}`);
    const value = constraints[key];
    if (value === undefined) continue;
    if (key.startsWith('padding')) {
      layer[key] = dimension(value, key);
    } else {
      layer[key] = signedDimension(value, key);
    }
  }
  return layer;
}

function spacing(constraints) {
  return ui.styleModifier(spacingLayer(constraints));
}

function readPosition(profile, style) {
  const source = record(profile, 'Position profile');
  const mode = source.mode;
  if (mode !== 'absolute' && mode !== 'flow') {
    throw new TypeError('Position mode must be absolute or flow.');
  }
  // A new position profile replaces its previous anchors, not the node's other style layers.
  for (const key of ANCHOR_FIELDS) delete style[key];
  style.position = mode === 'absolute' ? 'absolute' : 'relative';
  for (const key of Object.keys(source)) {
    if (!POSITION_FIELDS.has(key)) throw new TypeError(`Unknown position field: ${key}`);
    if (key === 'mode') continue;
    const value = source[key];
    if (value === undefined) continue;
    if (mode !== 'absolute') throw new TypeError('Anchors require absolute position.');
    style[key] = signedDimension(value, key);
  }
  return style;
}

function position(profile) {
  return ui.styleModifier(readPosition(profile, {}));
}

function readViewport(mode, style) {
  if (!VIEWPORT_MODES.has(mode)) throw new TypeError('Unsupported viewport overflow mode.');
  style.overflow = mode;
  // Native inline style applies an explicit clip field after overflow.
  style.clip = mode !== 'visible';
  return style;
}

function viewport(mode) {
  return layoutModifier(readViewport(mode, {}), false, false);
}

function layoutModifier(style, checkFrame, checkFlow) {
  if (checkFrame) validateBounds(style);
  if (checkFlow && style.flexDirection === undefined) throw new TypeError('A base flow direction is required.');
  const overflow = style.overflow;
  const checkViewport = overflow !== undefined;
  const scrollViewport = checkViewport && overflow !== 'visible' && overflow !== 'hidden';
  const modifier = ui.styleModifier(style);
  if (!checkFrame && !checkFlow && !checkViewport) return modifier;
  return node => {
    if (checkViewport) {
      if (!VIEWPORT_TYPES.has(node.type)) throw new TypeError(`Viewport is not supported on ${node.type}.`);
      if ((node.type === 'scroll') !== scrollViewport) {
        throw new TypeError('Scrolling overflow requires a scroll node; scroll nodes require scrolling overflow.');
      }
    }
    if (checkFlow && !FLOW_TYPES.has(node.type)) throw new TypeError(`Flow is not supported on ${node.type}.`);
    const result = modifier(node);
    if (checkFrame) validateBounds(result.style);
    return result;
  };
}

function frame(constraints) {
  const style = readFrame(constraints, {});
  return layoutModifier(style, Object.keys(style).length !== 0, false);
}

function readFlow(source, target) {
  for (const key of Object.keys(record(source, 'Flow profile'))) {
    if (!FLOW_FIELDS.has(key)) throw new TypeError(`Unknown flow field: ${key}`);
    const value = source[key];
    if (value === undefined) continue;
    switch (key) {
      case 'direction':
        if (value !== 'row' && value !== 'column') throw new TypeError('Flow direction must be row or column.');
        target.flexDirection = value;
        break;
      case 'gap': target.gap = dimension(value, 'gap'); break;
      case 'align':
        if (!ALIGNMENTS.has(value)) throw new TypeError('Unsupported cross-axis alignment.');
        target.alignItems = value;
        break;
      case 'justify':
        if (!JUSTIFICATIONS.has(value)) throw new TypeError('Unsupported main-axis justification.');
        target.justifyContent = value;
        break;
    }
  }
  return target;
}

function flowModifier(style) {
  return layoutModifier(style, false, true);
}

function flow(profile) {
  return flowModifier(readFlow(profile, { display: 'flex' }));
}

function compileResponsive(base, breakpoints, axis, profileKey, readProfile, compileProfile, style) {
  if (axis !== 'width' && axis !== 'height') throw new TypeError('Responsive axis must be width or height.');
  const thresholdKey = axis === 'width' ? 'minWidth' : 'minHeight';
  if (!Array.isArray(breakpoints)) throw new TypeError('Layout breakpoints must be an array.');
  readProfile(base, style);
  const thresholds = new Float64Array(breakpoints.length);
  const modifiers = new Array(breakpoints.length + 1);
  modifiers[0] = compileProfile(style);
  let previous = 0;
  for (let i = 0; i < breakpoints.length; i++) {
    const breakpoint = record(breakpoints[i], 'Layout breakpoint');
    for (const key of Object.keys(breakpoint)) {
      if (key !== thresholdKey && key !== profileKey) throw new TypeError(`Unknown breakpoint field: ${key}`);
    }
    const threshold = dimension(breakpoint[thresholdKey], `Breakpoint ${thresholdKey}`);
    const profile = breakpoint[profileKey];
    if (threshold <= previous) throw new RangeError('Breakpoints must be positive and strictly increasing.');
    thresholds[i] = threshold;
    previous = threshold;
    readProfile(profile, style);
    modifiers[i + 1] = compileProfile(style);
  }
  return availableExtent => {
    const extent = dimension(availableExtent, `Available ${axis}`);
    let lo = 0, hi = thresholds.length;
    while (lo < hi) {
      const mid = lo + Math.floor((hi - lo) / 2);
      if (extent < thresholds[mid]) hi = mid;
      else lo = mid + 1;
    }
    return modifiers[lo];
  };
}

function responsiveFlow(base, breakpoints, axis = 'width') {
  return compileResponsive(base, breakpoints, axis, 'flow',
    readFlow, flowModifier, { display: 'flex' });
}

function readLayout(profile, style) {
  for (const key of Object.keys(record(profile, 'Layout profile'))) {
    if (!LAYOUT_FIELDS.has(key)) throw new TypeError(`Unknown layout field: ${key}`);
    const value = profile[key];
    if (value === undefined) continue;
    if (key === 'frame') readFrame(value, style);
    else if (key === 'position') readPosition(value, style);
    else if (key === 'viewport') readViewport(value, style);
    else if (key === 'spacing') {
      // Resolve shorthands per profile before accumulating individual edges.
      Object.assign(style, ui.styleRecipe({ base: spacingLayer(value) })());
    } else {
      style.display = 'flex';
      readFlow(value, style);
    }
  }
  return style;
}

function compileLayoutProfile(style) {
  return layoutModifier(style, Object.keys(style).some(key => ITEM_FIELDS.has(key)), style.display === 'flex');
}

function profile(source) {
  return compileLayoutProfile(readLayout(source, {}));
}

function responsive(base, breakpoints, axis = 'width') {
  return compileResponsive(base, breakpoints, axis, 'layout',
    readLayout, compileLayoutProfile, {});
}

function adaptive(base, rules) {
  if (!Array.isArray(rules)) throw new TypeError('Adaptive layout rules must be an array.');
  const baseStyle = readLayout(base, {});
  const fallback = compileLayoutProfile(baseStyle);
  const count = rules.length;
  const bounds = new Float64Array(count * 4);
  const modifiers = new Array(count);
  for (let i = 0; i < count; i++) {
    const rule = record(rules[i], 'Adaptive layout rule');
    for (const key of Object.keys(rule)) {
      if (!ADAPTIVE_FIELDS.has(key)) throw new TypeError(`Unknown adaptive rule field: ${key}`);
    }
    const minWidth = rule.minWidth, maxWidth = rule.maxWidth;
    const minHeight = rule.minHeight, maxHeight = rule.maxHeight;
    if (minWidth === undefined && maxWidth === undefined && minHeight === undefined && maxHeight === undefined) {
      throw new TypeError('An adaptive rule requires at least one size bound.');
    }
    const offset = i * 4;
    const left = minWidth === undefined ? 0 : dimension(minWidth, 'Rule minWidth');
    const right = maxWidth === undefined ? Infinity : dimension(maxWidth, 'Rule maxWidth');
    const top = minHeight === undefined ? 0 : dimension(minHeight, 'Rule minHeight');
    const bottom = maxHeight === undefined ? Infinity : dimension(maxHeight, 'Rule maxHeight');
    if (left >= right || top >= bottom) throw new RangeError('Adaptive rule size intervals must be nonempty.');
    bounds[offset] = left;
    bounds[offset + 1] = right;
    bounds[offset + 2] = top;
    bounds[offset + 3] = bottom;
    modifiers[i] = compileLayoutProfile(readLayout(rule.layout, { ...baseStyle }));
  }
  return (availableWidth, availableHeight) => {
    const width = dimension(availableWidth, 'Available width');
    const height = dimension(availableHeight, 'Available height');
    for (let i = 0, offset = 0; i < count; i++, offset += 4) {
      if (width >= bounds[offset] && width < bounds[offset + 1] &&
          height >= bounds[offset + 2] && height < bounds[offset + 3]) return modifiers[i];
    }
    return fallback;
  };
}

/** Layout authoring lowered through the shared UI modifier and native style contracts. */
export const layout = Object.freeze({ frame, flow, spacing, position, viewport, profile, responsiveFlow, responsive, adaptive });
