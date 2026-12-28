/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui, normalizeFlexBasis, normalizeFlexFactor, normalizeLayoutExtent, normalizeGridValue } from './ui.js';
import { nativeDimension, compileSizeBounds, containsSize } from './layout-size.js';

const ITEM_FIELDS = new Set([
  'width', 'height', 'minWidth', 'maxWidth', 'minHeight', 'maxHeight',
  'flexGrow', 'flexShrink', 'flexBasis', 'aspectRatio',
]);
const FLOW_FIELDS = new Set(['direction', 'gap', 'lineGap', 'wrap', 'align', 'justify', 'alignContent']);
const SPACING_FIELDS = new Set([
  'padding', 'paddingX', 'paddingY', 'paddingLeft', 'paddingTop', 'paddingRight', 'paddingBottom',
  'margin', 'marginX', 'marginY', 'marginLeft', 'marginTop', 'marginRight', 'marginBottom',
]);
const ANCHOR_FIELDS = ['left', 'top', 'right', 'bottom'];
const POSITION_FIELDS = new Set(['mode', ...ANCHOR_FIELDS]);
const LAYOUT_FIELDS = new Set(['frame', 'flow', 'grid', 'gridItem', 'spacing', 'position', 'viewport', 'alignSelf']);
const GRID_FIELDS = new Set(['columns', 'rows', 'gap', 'align', 'justify']);
const GRID_TRACK_LIMIT = 65536;
const GRID_ITEM_KEYS = Object.freeze({ row: 'gridRow', column: 'gridColumn', rowSpan: 'rowSpan', columnSpan: 'columnSpan' });
const ADAPTIVE_FIELDS = new Set(['minWidth', 'maxWidth', 'minHeight', 'maxHeight', 'layout']);
const FLOW_TYPES = new Set(['root', 'panel', 'row', 'column', 'stack', 'scroll']);
const VIEWPORT_TYPES = new Set(['root', 'panel', 'row', 'column', 'stack', 'vector', 'button', 'canvas', 'scroll']);
const VIEWPORT_MODES = new Set(['visible', 'hidden', 'scroll-x', 'scroll-y', 'scroll']);
const ALIGNMENTS = new Set(['start', 'center', 'end', 'stretch']);
const ALIGN_CONTENTS = new Set(['start', 'center', 'end', 'stretch', 'between', 'around', 'evenly']);
const JUSTIFICATIONS = new Set(['start', 'center', 'end', 'between', 'around', 'evenly']);
const FLOW_WRAPS = new Set(['nowrap', 'wrap']);
const FLOW_DIRECTIONS = new Set(['row', 'column']);
const POSITIONS = new Set(['absolute', 'relative']);

/**
 * Resolve the same style vocabulary used by direct style and JSX authoring.
 * The final canonical check remains unconditional even with UI validation off.
 * @throws {TypeError} If value does not select an admitted native style value.
 */
const STYLE_CHOICE_CACHE = new Map();

function styleChoice(field, value, accepted) {
  if (typeof value !== 'string') throw new TypeError(`Invalid layout ${field}.`);
  const cacheKey = field + ':' + value;
  let canonical = STYLE_CHOICE_CACHE.get(cacheKey);
  if (canonical === undefined) {
    canonical = ui.style({ [field]: value })[field];
    if (STYLE_CHOICE_CACHE.size < 2048) STYLE_CHOICE_CACHE.set(cacheKey, canonical);
  }
  if (!accepted.has(canonical)) throw new TypeError(`Unsupported layout ${field}: ${value}`);
  return canonical;
}

function record(value, label) {
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new TypeError(`${label} must be an object.`);
  }
  return value;
}


function dimension(value, name) {
  nativeDimension(value, name);
  // Keep the existing authored style values; only selectors compare in native precision.
  return value === 0 ? 0 : value;
}

function extentFloat(value) {
  return Math.fround(typeof value === 'number' ? value : Number(value.slice(0, -1)) / 100);
}

function validateRange(style, min, max) {
  const lower = style[min], upper = style[max];
  if (lower == null || upper == null || typeof lower !== typeof upper) return;
  // Match UiInlineDimensions / UiFlexBasis.parseInline: percent is divided
  // in binary64, then both logical and relative extents become native floats.
  if (extentFloat(lower) > extentFloat(upper)) {
    throw new RangeError(`${min} must not exceed ${max} in the same unit.`);
  }
}

function validateBounds(style) {
  validateRange(style, 'minWidth', 'maxWidth');
  validateRange(style, 'minHeight', 'maxHeight');
}

function readFrame(constraints, style) {
  const source = record(constraints, 'Frame constraints');
  for (const key in source) {
    if (!Object.prototype.hasOwnProperty.call(source, key)) continue;
    if (!ITEM_FIELDS.has(key)) throw new TypeError(`Unknown frame constraint: ${key}`);
    const value = constraints[key];
    if (key === 'flexBasis') {
      const basis = normalizeFlexBasis(value);
      if (basis != null) style[key] = basis;
    } else if (key === 'flexGrow' || key === 'flexShrink') {
      const factor = normalizeFlexFactor(key, value);
      if (factor != null) style[key] = factor;
    } else {
      const extent = normalizeLayoutExtent(key, value);
      if (extent != null) style[key] = extent;
    }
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
  const source = record(constraints, 'Spacing constraints');
  for (const key in source) {
    if (!Object.prototype.hasOwnProperty.call(source, key)) continue;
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
  const mode = styleChoice('position', source.mode, POSITIONS);
  // A new position profile replaces its previous anchors, not the node's other style layers.
  for (const key of ANCHOR_FIELDS) delete style[key];
  style.position = mode;
  for (const key in source) {
    if (!Object.prototype.hasOwnProperty.call(source, key)) continue;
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
  const overflow = styleChoice('overflow', mode, VIEWPORT_MODES);
  style.overflow = overflow;
  // Native inline style applies an explicit clip field after overflow.
  style.clip = overflow !== 'visible';
  return style;
}

function viewport(mode) {
  return layoutModifier(readViewport(mode, {}), false, false);
}

function layoutModifier(style, checkFrame, checkFlow, checkGrid = false) {
  if (checkFrame) validateBounds(style);
  if (checkFlow && style.flexDirection === undefined) throw new TypeError('A base flow direction is required.');
  const overflow = style.overflow;
  const checkViewport = overflow !== undefined;
  const scrollViewport = checkViewport && overflow !== 'visible' && overflow !== 'hidden';
  const modifier = ui.styleModifier(style);
  if (!checkFrame && !checkFlow && !checkGrid && !checkViewport) return modifier;
  return node => {
    if (checkViewport) {
      if (!VIEWPORT_TYPES.has(node.type)) throw new TypeError(`Viewport is not supported on ${node.type}.`);
      if ((node.type === 'scroll') !== scrollViewport) {
        throw new TypeError('Scrolling overflow requires a scroll node; scroll nodes require scrolling overflow.');
      }
    }
    if ((checkFlow || checkGrid) && !FLOW_TYPES.has(node.type)) throw new TypeError(`Container flow is not supported on ${node.type}.`);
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
  target.gridTemplateColumns = 'none';
  target.gridTemplateRows = 'none';
  const flowSource = record(source, 'Flow profile');
  for (const key in flowSource) {
    if (!Object.prototype.hasOwnProperty.call(flowSource, key)) continue;
    if (!FLOW_FIELDS.has(key)) throw new TypeError(`Unknown flow field: ${key}`);
    const value = source[key];
    if (value === undefined) continue;
    switch (key) {
      case 'direction':
        target.flexDirection = styleChoice('flexDirection', value, FLOW_DIRECTIONS);
        break;
      case 'gap': target.gap = dimension(value, 'gap'); break;
      case 'lineGap': target.lineGap = dimension(value, 'lineGap'); break;
      case 'wrap':
        target.flexWrap = styleChoice('flexWrap', value, FLOW_WRAPS);
        break;
      case 'align':
        target.alignItems = styleChoice('alignItems', value, ALIGNMENTS);
        break;
      case 'justify':
        target.justifyContent = styleChoice('justifyContent', value, JUSTIFICATIONS);
        break;
      case 'alignContent':
        target.alignContent = styleChoice('alignContent', value, ALIGN_CONTENTS);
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

// Helpers serialize only the scalar wire grammar accepted by the native parser.
function gridNumber(value, label) {
  if (typeof value !== 'number' || value < 0 || !Number.isFinite(value)) throw new TypeError(label + ' must be a nonnegative number.');
  return String(value === 0 ? 0 : value);
}

function gridToken(token) {
  const value = normalizeGridValue('gridTemplateColumns', token);
  if (value === 'none' || value.includes(' ')) throw new TypeError('Expected exactly one Grid track.');
  return value;
}

function gridSegments(parts, key, limit) {
  if (!parts.length || parts.length > limit) throw new TypeError('Grid track count exceeds the allowed capacity.');
  const segments = new Array(parts.length);
  let count = 0;
  for (let i = 0; i < parts.length; i++) {
    const part = parts[i];
    if (typeof part !== 'number' && typeof part !== 'string') throw new TypeError('Grid segments must be numbers or track strings.');
    const segment = normalizeGridValue(key, typeof part === 'number' ? gridNumber(part, 'Fixed track') : part);
    if (segment === 'none') throw new TypeError('Use none as the entire Grid template.');
    count++;
    for (let offset = segment.indexOf(' '); offset >= 0; offset = segment.indexOf(' ', offset + 1)) count++;
    if (count > limit) throw new TypeError('Grid track count exceeds the allowed capacity.');
    segments[i] = segment;
  }
  return segments.join(' ');
}

function repeatTracks(count, ...pattern) {
  if (!Number.isInteger(count) || count < 1 || count > GRID_TRACK_LIMIT) {
    throw new RangeError('Grid repetition count must be an integer between 1 and 65536.');
  }
  const segment = gridSegments(pattern, 'gridTemplateColumns', Math.floor(GRID_TRACK_LIMIT / count));
  return count === 1 ? segment : (segment + ' ').repeat(count - 1) + segment;
}

const track = Object.freeze({
  fixed: size => gridToken(gridNumber(size, 'Fixed track')),
  auto: () => 'auto',
  repeat: repeatTracks,
  fr: weight => gridToken(gridNumber(weight, 'Fractional weight') + 'fr'),
  minmax: (min, max) => gridToken('minmax(' + gridNumber(min, 'Minimum') + ',' +
    (max === 'auto' ? max : gridNumber(max, 'Maximum')) + ')'),
  minmaxFr: (min, weight) => gridToken('minmax(' + gridNumber(min, 'Minimum') + ',' +
    gridNumber(weight, 'Fractional weight') + 'fr)'),
});

function gridTemplate(value, key) {
  if (!Array.isArray(value)) return normalizeGridValue(key, value);
  return gridSegments(value, key, GRID_TRACK_LIMIT);
}

function readGrid(profile, style) {
  const layer = {};
  const source = record(profile, 'Grid profile');
  for (const key in source) {
    if (!Object.prototype.hasOwnProperty.call(source, key)) continue;
    if (!GRID_FIELDS.has(key)) throw new TypeError('Unknown Grid field: ' + key);
    const value = profile[key];
    if (value == null) continue;
    switch (key) {
      case 'columns': layer.gridTemplateColumns = gridTemplate(value, 'gridTemplateColumns'); break;
      case 'rows': layer.gridTemplateRows = gridTemplate(value, 'gridTemplateRows'); break;
      case 'gap': layer.gap = dimension(value, 'gap'); break;
      case 'align':
        layer.alignItems = styleChoice('alignItems', value, ALIGNMENTS);
        break;
      case 'justify':
        layer.justifyContent = styleChoice('justifyContent', value, JUSTIFICATIONS);
        break;
    }
  }
  Object.assign(style, ui.style(style, layer));
  return style;
}

function readGridItem(profile, style) {
  const layer = {};
  const source = record(profile, 'Grid item profile');
  for (const key in source) {
    if (!Object.prototype.hasOwnProperty.call(source, key)) continue;
    if (!Object.prototype.hasOwnProperty.call(GRID_ITEM_KEYS, key)) throw new TypeError('Unknown Grid item field: ' + key);
    const field = GRID_ITEM_KEYS[key];
    const value = normalizeGridValue(field, profile[key]);
    if (value != null) layer[field] = value;
  }
  Object.assign(style, ui.style(style, layer));
  return style;
}

function grid(profile) {
  return layoutModifier(readGrid(profile, {}), false, false, true);
}

function gridItem(profile) {
  return ui.styleModifier(readGridItem(profile, {}));
}

function compileResponsive(base, breakpoints, axis, profileKey, readProfile, compileProfile, style) {
  if (axis !== 'width' && axis !== 'height') throw new TypeError('Responsive axis must be width or height.');
  const thresholdKey = axis === 'width' ? 'minWidth' : 'minHeight';
  if (!Array.isArray(breakpoints)) throw new TypeError('Layout breakpoints must be an array.');
  readProfile(base, style);
  const thresholds = new Float32Array(breakpoints.length);
  const modifiers = new Array(breakpoints.length + 1);
  modifiers[0] = compileProfile(style);
  let previous = 0;
  for (let i = 0; i < breakpoints.length; i++) {
    const breakpoint = record(breakpoints[i], 'Layout breakpoint');
    for (const key in breakpoint) {
      if (!Object.prototype.hasOwnProperty.call(breakpoint, key)) continue;
      if (key !== thresholdKey && key !== profileKey) throw new TypeError(`Unknown breakpoint field: ${key}`);
    }
    const threshold = nativeDimension(breakpoint[thresholdKey], `Breakpoint ${thresholdKey}`);
    const profile = breakpoint[profileKey];
    if (threshold <= previous) throw new RangeError('Breakpoints must be positive and strictly increasing at native float precision.');
    thresholds[i] = threshold;
    previous = threshold;
    readProfile(profile, style);
    modifiers[i + 1] = compileProfile(style);
  }
  return availableExtent => {
    const extent = nativeDimension(availableExtent, `Available ${axis}`);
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
  record(profile, 'Layout profile');
  if (profile.flow !== undefined && profile.grid !== undefined) throw new TypeError('A profile cannot declare both flow and grid.');
  for (const key in profile) {
    if (!Object.prototype.hasOwnProperty.call(profile, key)) continue;
    if (!LAYOUT_FIELDS.has(key)) throw new TypeError(`Unknown layout field: ${key}`);
    const value = profile[key];
    if (value === undefined) continue;
    if (key === 'frame') readFrame(value, style);
    else if (key === 'grid') readGrid(value, style);
    else if (key === 'gridItem') readGridItem(value, style);
    else if (key === 'position') readPosition(value, style);
    else if (key === 'viewport') readViewport(value, style);
    else if (key === 'alignSelf') style.alignSelf = styleChoice('alignSelf', value, ALIGNMENTS);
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
  const gridActive = style.gridTemplateColumns != null && style.gridTemplateColumns !== 'none';
  const gridFields = style.gridTemplateColumns !== undefined || style.gridTemplateRows !== undefined;
  let hasItemFields = false;
  for (const key in style) {
    if (!Object.prototype.hasOwnProperty.call(style, key)) continue;
    if (ITEM_FIELDS.has(key)) { hasItemFields = true; break; }
  }
  return layoutModifier(style, hasItemFields,
    style.display === 'flex' && !gridActive, gridFields);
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
  const bounds = new Float32Array(count * 4);
  const modifiers = new Array(count);
  for (let i = 0; i < count; i++) {
    const rule = record(rules[i], 'Adaptive layout rule');
    for (const key in rule) {
      if (!Object.prototype.hasOwnProperty.call(rule, key)) continue;
      if (!ADAPTIVE_FIELDS.has(key)) throw new TypeError(`Unknown adaptive rule field: ${key}`);
    }
    bounds.set(compileSizeBounds(rule.minWidth, rule.maxWidth, rule.minHeight, rule.maxHeight, 'Adaptive rule'), i * 4);
    modifiers[i] = compileLayoutProfile(readLayout(rule.layout, { ...baseStyle }));
  }
  return (availableWidth, availableHeight) => {
    const width = nativeDimension(availableWidth, 'Available width');
    const height = nativeDimension(availableHeight, 'Available height');
    for (let i = 0, offset = 0; i < count; i++, offset += 4) {
      if (containsSize(bounds, offset, width, height)) return modifiers[i];
    }
    return fallback;
  };
}

/** Layout authoring lowered through the shared UI modifier and native style contracts. */
export const layout = Object.freeze({ frame, flow, grid, gridItem, track, spacing, position, viewport, profile, responsiveFlow, responsive, adaptive });
