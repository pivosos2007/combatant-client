/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { range } from './range.js';

const HEX = /^#[\da-f]{6}(?:[\da-f]{2})?$/i;
const HEX_BYTES = Array.from({ length: 256 }, (_, i) => i.toString(16).padStart(2, '0').toUpperCase());
const NORMALIZE_CACHE = new Map();
const ARGB_CACHE = new Map();

function normalize(value, label = 'Color') {
  if (typeof value === 'string' && (value.length === 7 || value.length === 9)) {
    const cached = NORMALIZE_CACHE.get(value);
    if (cached !== undefined) return cached;
    if (HEX.test(value)) {
      const normalized = (value.length === 7 ? '#FF' + value.slice(1) : value).toUpperCase();
      if (NORMALIZE_CACHE.size < 2048) NORMALIZE_CACHE.set(value, normalized);
      return normalized;
    }
  }
  if (typeof value !== 'string' || (value.length !== 7 && value.length !== 9) || !HEX.test(value)) {
    throw new TypeError(`${label} must be #RRGGBB or #AARRGGBB.`);
  }
  return (value.length === 7 ? '#FF' + value.slice(1) : value).toUpperCase();
}

function parseNormalizedArgb(normalized) {
  const cached = ARGB_CACHE.get(normalized);
  if (cached !== undefined) return cached;
  const raw = Number.parseInt(normalized.slice(1), 16) >>> 0;
  if (ARGB_CACHE.size < 2048) ARGB_CACHE.set(normalized, raw);
  return raw;
}

function fromArgb(value) {
  if (!Number.isInteger(value) || value < -0x80000000 || value > 0xffffffff) {
    throw new TypeError('Packed ARGB must be a signed or unsigned 32-bit integer.');
  }
  const argb = value >>> 0;
  return '#' + HEX_BYTES[(argb >>> 24) & 255] + HEX_BYTES[(argb >>> 16) & 255] +
    HEX_BYTES[(argb >>> 8) & 255] + HEX_BYTES[argb & 255];
}

function toArgbInt(value) {
  return parseNormalizedArgb(normalize(value)) | 0;
}

function alphaByte(value) {
  return (parseNormalizedArgb(normalize(value)) >>> 24) & 255;
}

function withAlphaByte(value, alpha) {
  const resolved = normalize(value);
  if (!Number.isInteger(alpha) || alpha < 0 || alpha > 255) {
    throw new TypeError('Alpha must be an integer in [0, 255].');
  }
  return '#' + HEX_BYTES[alpha] + resolved.slice(3);
}

function finite(value, label) {
  if (!Number.isFinite(value)) throw new TypeError(`${label} must be a finite number.`);
  return value;
}

function channel(value, max, label) {
  finite(value, label);
  if (value < 0 || value > max) throw new RangeError(`${label} must be in [0, ${max}].`);
  return value;
}

function wrapHue(value) {
  const hue = finite(value, 'Hue') % 360;
  return (hue + 360) % 360;
}

/** Quantize straight (not premultiplied) RGB and alpha channels to the nearest byte. */
function fromRgb(red, green, blue, alpha = 255) {
  const r = Math.round(channel(red, 255, 'Red'));
  const g = Math.round(channel(green, 255, 'Green'));
  const b = Math.round(channel(blue, 255, 'Blue'));
  const a = Math.round(channel(alpha, 255, 'Alpha'));
  return fromArgb((a << 24) | (r << 16) | (g << 8) | b);
}

function toRgba(value) {
  const argb = toArgbInt(value);
  return [(argb >>> 16) & 255, (argb >>> 8) & 255, argb & 255, argb >>> 24];
}

function hsvToRgb(hue, saturation, brightness) {
  const h = wrapHue(hue), s = channel(saturation, 100, 'Saturation') / 100;
  const v = channel(brightness, 100, 'Brightness') / 100;
  const chroma = v * s, x = chroma * (1 - Math.abs((h / 60) % 2 - 1)), m = v - chroma;
  let r, g, b;
  if (h < 60) { r = chroma; g = x; b = 0; }
  else if (h < 120) { r = x; g = chroma; b = 0; }
  else if (h < 180) { r = 0; g = chroma; b = x; }
  else if (h < 240) { r = 0; g = x; b = chroma; }
  else if (h < 300) { r = x; g = 0; b = chroma; }
  else { r = chroma; g = 0; b = x; }
  return [Math.round((r + m) * 255), Math.round((g + m) * 255), Math.round((b + m) * 255)];
}

function fromHsv(hue, saturation, brightness, alpha = 100) {
  const a = Math.round(channel(alpha, 100, 'Alpha percent') * 255 / 100);
  const [r, g, b] = hsvToRgb(hue, saturation, brightness);
  return fromArgb((a << 24) | (r << 16) | (g << 8) | b);
}

/** Achromatic colors have no determined hue; the optional hint comes from the caller. */
function toHsv(value, achromaticHue = 0) {
  const hint = wrapHue(achromaticHue);
  const argb = toArgbInt(value);
  const r = ((argb >>> 16) & 255) / 255, g = ((argb >>> 8) & 255) / 255, b = (argb & 255) / 255;
  const max = Math.max(r, g, b), delta = max - Math.min(r, g, b);
  let hue = hint;
  if (delta > 0) {
    const sector = max === r ? (g - b) / delta % 6 : max === g ? (b - r) / delta + 2 : (r - g) / delta + 4;
    hue = wrapHue(sector * 60);
  }
  return { hue, saturation: max === 0 ? 0 : delta / max * 100, brightness: max * 100,
    alpha: (argb >>> 24) / 255 * 100 };
}

/** Resolved alpha-first color values; no theme lookup or implicit channel coercion. */
export const color = Object.freeze({ normalize, fromArgb, toArgbInt, alphaByte, withAlphaByte,
  clamp: range.clamp, wrapHue, fromRgb, toRgba, hsvToRgb, fromHsv, toHsv });

function nativeFloat(value, label) {
  const rounded = typeof value === 'number' ? Math.fround(value) : NaN;
  if (!Number.isFinite(rounded)) throw new TypeError(`${label} must be a finite native float.`);
  return rounded || 0;
}

const SOLID_FIELDS = ['fill'];
const LINEAR_FIELDS = ['startColor', 'endColor', 'angle', 'offset'];
const CORNER_FIELDS = ['topLeftColor', 'topRightColor', 'bottomRightColor', 'bottomLeftColor'];

function strokeAdmission(colors) {
  // UiShapeRenderer gates submission on stroke alpha before resolving the explicit
  // gradient/corner colors. Use the most opaque endpoint, not the first one.
  let result = colors[0];
  let bestAlpha = (parseNormalizedArgb(result) >>> 24) & 255;
  for (let i = 1; i < colors.length; i++) {
    const candidate = colors[i];
    const candidateAlpha = (parseNormalizedArgb(candidate) >>> 24) & 255;
    if (candidateAlpha > bestAlpha) {
      result = candidate;
      bestAlpha = candidateAlpha;
    }
  }
  return result;
}

/** Read a complete detached fill through the tracked value path after validating its shape. */
function readFill(fill, label) {
  if (fill === null || typeof fill !== 'object' ||
      (Object.getPrototypeOf(fill) !== Object.prototype && Object.getPrototypeOf(fill) !== null)) {
    throw new TypeError(`${label} requires a complete fill paint record.`);
  }
  const descriptors = Object.getOwnPropertyDescriptors(fill);
  const keys = Reflect.ownKeys(descriptors);
  let fields = null;
  if (keys.length === 1) {
    if (Object.hasOwn(descriptors, 'fill')) fields = SOLID_FIELDS;
  } else if (keys.length === 4) {
    if (Object.hasOwn(descriptors, 'startColor') && Object.hasOwn(descriptors, 'endColor') &&
        Object.hasOwn(descriptors, 'angle') && Object.hasOwn(descriptors, 'offset')) {
      fields = LINEAR_FIELDS;
    } else if (Object.hasOwn(descriptors, 'topLeftColor') && Object.hasOwn(descriptors, 'topRightColor') &&
        Object.hasOwn(descriptors, 'bottomRightColor') && Object.hasOwn(descriptors, 'bottomLeftColor')) {
      fields = CORNER_FIELDS;
    }
  }
  if (fields === null) {
    throw new TypeError(`${label} requires one complete fill paint with enumerable data fields.`);
  }
  const count = fields.length;
  for (let i = 0; i < count; i++) {
    const descriptor = descriptors[fields[i]];
    if (!descriptor.enumerable || !Object.hasOwn(descriptor, 'value')) {
      throw new TypeError(`${label} requires one complete fill paint with enumerable data fields.`);
    }
  }
  const values = new Array(count);
  for (let i = 0; i < count; i++) {
    const key = fields[i];
    // Observe tracked props without accepting values different from the validated record.
    const value = Reflect.get(fill, key);
    if (!Object.is(value, descriptors[key].value)) throw new TypeError(`Inconsistent ${label.toLowerCase()} paint field: ${key}`);
    values[i] = value;
  }
  return { fields, values };
}

/** Lower an existing fill fragment into the independent native stroke channel. */
function stroke(fill) {
  const { fields, values } = readFill(fill, 'Stroke');
  if (fields === LINEAR_FIELDS) {
    const start = normalize(values[0]);
    const end = normalize(values[1]);
    return Object.freeze({ stroke: strokeAdmission([start, end]), strokeStartColor: start, strokeEndColor: end,
      strokeAngle: nativeFloat(values[2], 'Stroke angle'), strokeOffset: nativeFloat(values[3], 'Stroke offset') });
  }
  const colors = new Array(values.length);
  for (let i = 0; i < values.length; i++) colors[i] = normalize(values[i]);
  // Explicit equal corners also prevent a solid stroke from inheriting a linear fill.
  const [tl, tr = tl, br = tl, bl = tl] = colors;
  return Object.freeze({ stroke: strokeAdmission(colors), strokeTopLeftColor: tl, strokeTopRightColor: tr,
    strokeBottomRightColor: br, strokeBottomLeftColor: bl });
}

/** Lower solid or two-color fill to the text renderer's existing per-line paint. */
function text(fill) {
  const { fields, values } = readFill(fill, 'Text');
  if (fields === SOLID_FIELDS) {
    return Object.freeze({ color: normalize(values[0]), textGradient: false });
  }
  if (fields !== LINEAR_FIELDS) throw new TypeError('Text paint does not support corner fills.');
  // UiTextNodeRenderer has no gradient offset slot. Reject even an unrounded
  // nonzero input rather than silently dropping an authored coordinate.
  if (values[3] !== 0) throw new TypeError('Text gradient offset must be zero.');
  const start = normalize(values[0], 'Start color');
  const end = normalize(values[1], 'End color');
  return Object.freeze({ color: start, textGradient: true,
    gradientStartColor: start, gradientEndColor: end, gradientAngle: nativeFloat(values[2], 'Text gradient angle') });
}

const PATH_OPTIONS = ['stroke', 'fill', 'strokeWidth', 'baselineValue'];

function pathFill(value, label) {
  const { fields, values } = readFill(value, label);
  if (fields === SOLID_FIELDS) return { solid: normalize(values[0], `${label} fill`) };
  if (fields !== LINEAR_FIELDS) throw new TypeError(`${label} does not support corner fills.`);
  const start = normalize(values[0], `${label} start color`);
  const end = normalize(values[1], `${label} end color`);
  const angle = nativeFloat(values[2], `${label} angle`);
  const offset = nativeFloat(values[3], `${label} offset`);
  if (offset !== 0) throw new RangeError(`${label} offset must be zero; native path gradients follow path progress.`);
  if (angle !== 90) throw new TypeError(`${label} angle must be 90; native path gradients follow path progress.`);
  return { start, end };
}

/** Native path stroke/area paint; path gradients follow path progress, not a box angle. */
function path(options) {
  if (options === null || typeof options !== 'object' || Array.isArray(options) ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Path paint options must be a plain record.');
  }
  const descriptors = Object.getOwnPropertyDescriptors(options);
  const o = Object.create(null);
  for (const key of Reflect.ownKeys(descriptors)) {
    if (typeof key !== 'string' || !PATH_OPTIONS.includes(key) || !descriptors[key].enumerable ||
        !Object.hasOwn(descriptors[key], 'value')) {
      throw new TypeError(`Unknown or invalid path paint option: ${String(key)}.`);
    }
    const observed = Reflect.get(options, key);
    if ((descriptors[key].value === null || typeof descriptors[key].value !== 'object' ||
         observed === null || typeof observed !== 'object') && !Object.is(observed, descriptors[key].value)) {
      throw new TypeError(`Inconsistent path paint option: ${key}.`);
    }
    o[key] = observed;
  }
  if (!Object.hasOwn(o, 'stroke') && !Object.hasOwn(o, 'fill')) {
    throw new TypeError('Path paint requires a stroke or fill.');
  }
  const result = {};
  if (Object.hasOwn(o, 'stroke')) {
    const stroke = pathFill(o.stroke, 'Path stroke');
    if (stroke.solid !== undefined) result.stroke = stroke.solid;
    else { result.strokeStartColor = stroke.start; result.strokeEndColor = stroke.end; }
  }
  if (Object.hasOwn(o, 'strokeWidth')) {
    const width = nativeFloat(o.strokeWidth, 'Path stroke width');
    if (width < 0) throw new RangeError('Path stroke width must be nonnegative.');
    result.strokeWidth = width;
  }
  if (Object.hasOwn(o, 'fill')) {
    const fill = pathFill(o.fill, 'Path fill');
    result.area = true;
    if (fill.solid !== undefined) result.fill = fill.solid;
    else { result.fillStartColor = fill.start; result.fillEndColor = fill.end; }
  }
  if (Object.hasOwn(o, 'baselineValue')) {
    if (!Object.hasOwn(o, 'fill')) throw new TypeError('Path baselineValue requires a fill paint.');
    result.baselineValue = finite(o.baselineValue, 'Path baselineValue');
  }
  return Object.freeze(result);
}

/** Complete paint fragments lowered to the supported native fill, stroke, path and text channels. */
export const paint = Object.freeze({
  stroke, text, path,
  solid(value) {
    return Object.freeze({ fill: normalize(value) });
  },
  linear(start, end, angle = 90, offset = 0) {
    return Object.freeze({
      startColor: normalize(start, 'Start color'), endColor: normalize(end, 'End color'),
      angle: nativeFloat(angle, 'Gradient angle'), offset: nativeFloat(offset, 'Gradient offset'),
    });
  },
  corners(topLeft, topRight, bottomRight, bottomLeft) {
    return Object.freeze({
      topLeftColor: normalize(topLeft, 'Top-left color'),
      topRightColor: normalize(topRight, 'Top-right color'),
      bottomRightColor: normalize(bottomRight, 'Bottom-right color'),
      bottomLeftColor: normalize(bottomLeft, 'Bottom-left color'),
    });
  },
});
