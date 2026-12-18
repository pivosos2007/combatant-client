/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { assets } from './assets.js';
import { color, paint } from './paint.js';
import { ui } from './ui.js';

const OPTIONS = new Set(['key', 'style', 'sampling', 'tint', 'alphaMask', 'gradient']);
const SAMPLING = new Set(['default', 'nearest', 'linear']);

/**
 * Compiles the two-color linear paint supported by the native image alpha-mask path.
 * @param {object} value - Plain record with own enumerable data fields startColor,
 * endColor, angle (degrees) and offset (must be zero).
 * @returns {object} Canonical linear paint from paint.linear; no native resource is acquired.
 * @throws {TypeError} If the paint record or its fields are unsupported or malformed.
 * @throws {RangeError} If the offset is nonzero.
 */
function maskGradient(value) {
  if (value === null || typeof value !== 'object' ||
      (Object.getPrototypeOf(value) !== Object.prototype && Object.getPrototypeOf(value) !== null)) {
    throw new TypeError('Image gradient must be a linear paint record.');
  }
  const fields = ['startColor', 'endColor', 'angle', 'offset'];
  const keys = Reflect.ownKeys(value);
  if (keys.length !== fields.length || keys.some(key => !fields.includes(key))) {
    throw new TypeError('Image gradient requires one complete linear paint.');
  }
  const parts = Object.create(null);
  for (const key of fields) {
    const field = Object.getOwnPropertyDescriptor(value, key);
    if (!field?.enumerable || !Object.hasOwn(field, 'value') || field.value === undefined) {
      throw new TypeError('Invalid image gradient field: ' + key);
    }
    parts[key] = field.value;
  }
  if (parts.offset !== 0) throw new RangeError('Image gradient offset must be zero.');
  return paint.linear(parts.startColor, parts.endColor, parts.angle, parts.offset);
}

/**
 * Validates options and compiles the style modifier before inspecting asset readiness.
 * @param {object} options - Plain record of supported own enumerable data options.
 * @returns {object} Invocation-local normalized options; a gradient requires alphaMask:true
 * and excludes a solid tint. The style modifier is absent when no style was supplied.
 * @throws {TypeError} If an option is unknown, malformed or incompatible with another option.
 * @throws {RangeError} If the gradient offset is nonzero.
 */
function optionsOf(options) {
  if (options === null || typeof options !== 'object' ||
      (Object.getPrototypeOf(options) !== Object.prototype && Object.getPrototypeOf(options) !== null)) {
    throw new TypeError('Image options must be a plain record.');
  }
  const out = Object.create(null);
  for (const key of Reflect.ownKeys(options)) {
    const field = Object.getOwnPropertyDescriptor(options, key);
    if (!OPTIONS.has(key) || !field?.enumerable || !Object.hasOwn(field, 'value')) {
      throw new TypeError('Invalid image option: ' + String(key));
    }
    out[key] = field.value;
  }
  if (out.key !== undefined && typeof out.key !== 'string') throw new TypeError('Invalid image key.');
  if (out.alphaMask !== undefined && typeof out.alphaMask !== 'boolean') throw new TypeError('Invalid alpha mask.');
  if (out.sampling !== undefined && !SAMPLING.has(out.sampling)) throw new TypeError('Invalid image sampling.');
  if (out.tint !== undefined) out.tint = color.normalize(out.tint);
  if (out.gradient !== undefined) {
    if (out.alphaMask !== true || out.tint !== undefined) {
      throw new TypeError('Image gradient requires alphaMask:true and excludes tint.');
    }
    out.gradient = maskGradient(out.gradient);
  }
  // Canonical style admission is shared with other native nodes.
  out.modifier = out.style === undefined ? undefined : ui.styleModifier(out.style);
  return out;
}

/**
 * Selects the filter override representable by the current native image path.
 * A nonzero generation or revision selects versioned resolution. Versioned textures and
 * media artwork require unspecified color encoding; explicit sampling must agree with the
 * observed policy. Legacy textures cannot represent nearest or explicit mask filtering.
 *
 * @param {object} view - Validated ready asset metadata snapshot.
 * @param {'default'|'nearest'|'linear'} requested - Authored filter policy.
 * @param {boolean} mask - Whether alpha-mask rendering is requested.
 * @returns {'default'|'nearest'|'linear'} Filter to emit; default omits filterMode so the
 * versioned renderer resolves the current provider policy. Legacy filtering uses the snapshot.
 * @throws {TypeError} If the kind, encoding or filter is unsupported or conflicts with metadata.
 */
function samplingFor(view, requested, mask) {
  const versioned = (view.generation !== 0 && view.generation !== 0n) ||
    (view.revision !== 0 && view.revision !== 0n);
  if (view.kind !== 'texture' && !(versioned && view.kind === 'media-artwork')) {
    throw new TypeError('Unsupported image asset kind: ' + view.kind);
  }
  if (versioned && view.colorEncoding !== 'unspecified') {
    throw new TypeError('Explicit color encoding is not supported by versioned image rendering.');
  }
  if (requested !== 'default' && view.sampling !== 'default' && requested !== view.sampling) {
    throw new TypeError('Image sampling conflicts with asset metadata.');
  }
  // For a versioned asset, DEFAULT must remain a draw-time policy, not an
  // explicit override captured from a possibly superseded metadata snapshot.
  // UiImageRendererBridge resolves the current provider policy and checks its lease.
  // Legacy textures do not have that ingress and still need explicit lowering.
  if (versioned) return requested;
  const effective = requested === 'default' ? view.sampling : requested;
  if (effective === 'nearest' || (mask && effective !== 'default')) {
    throw new TypeError('Requested sampling is unsupported by unversioned image rendering.');
  }
  return effective;
}

/**
 * Builds a passive native image or unavailable presentation from detached asset metadata.
 * A ready snapshot authorizes presentation only; the native renderer must resolve the
 * original request and admit any current resource lease before drawing. The image and default
 * spacer have different native types, so equal keys alone do not preserve retained identity.
 *
 * @param {object} request - Original provider request with intrinsic dimensions in logical UI units.
 * @param {object|null} metadata - Snapshot for that request, or null when no reference exists.
 * The producer is responsible for matching the snapshot to the request.
 * @param {object} [options] - Key, style, filter and optional tint or alpha-mask gradient.
 * @param {function(object|null,number,number):*} [unavailable] - Synchronous custom placeholder;
 * receives a frozen metadata copy (or null) and intrinsic width/height in logical UI units.
 * Its return is not modified or made passive by this helper.
 * @returns {*} A normalized image when ready, otherwise the custom placeholder result or a
 * passive spacer. Default spacer reserves metadata dimensions, or request dimensions for null;
 * authored style may override them. Exactly one presentation branch is selected.
 * @throws {TypeError} If request, metadata, options or applicable ready-path capabilities are invalid.
 * @throws {RangeError} If the gradient offset is nonzero.
 */
function present(request, metadata, options = {}, unavailable) {
  const config = optionsOf(options);
  if (unavailable !== undefined && typeof unavailable !== 'function') {
    throw new TypeError('Invalid image placeholder renderer.');
  }
  const styled = node => config.modifier === undefined ? node : ui.modify(node, config.modifier);
  return assets.present(request, metadata, (original, view) => {
    const sampling = samplingFor(view, config.sampling ?? 'default', config.alphaMask === true);
    const props = {
      assetType: original.assetType, asset: original.asset,
      intrinsicWidth: original.intrinsicWidth, intrinsicHeight: original.intrinsicHeight,
      interactive: false, pointerEvents: 'none',
    };
    if (sampling !== 'default') props.filterMode = sampling;
    if (config.tint !== undefined) props.tint = config.tint;
    if (config.alphaMask !== undefined) props.alphaMask = config.alphaMask;
    if (config.gradient !== undefined) {
      props.gradientEnabled = true;
      props.gradientStartColor = config.gradient.startColor;
      props.gradientEndColor = config.gradient.endColor;
      props.gradientAngle = config.gradient.angle;
    }
    return styled(ui.image({ key: config.key, props }));
  }, (view, width, height) => unavailable === undefined
    ? styled(ui.spacer({ key: config.key, style: { width, height }, interactive: false, pointerEvents: 'none' }))
    : unavailable(view, width, height));
}

/** Detached image authoring; native resolution, resource generation and submission remain owner-controlled. */
export const assetImage = Object.freeze({ present });
