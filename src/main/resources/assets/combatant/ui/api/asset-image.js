/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { assets } from './assets.js';
import { color } from './paint.js';
import { ui } from './ui.js';

const OPTIONS = new Set(['key', 'style', 'sampling', 'tint', 'alphaMask']);
const SAMPLING = new Set(['default', 'nearest', 'linear']);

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
  // Canonical style admission is shared with other native nodes.
  out.modifier = out.style === undefined ? undefined : ui.styleModifier(out.style);
  return out;
}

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
  const effective = requested === 'default' ? view.sampling : requested;
  if (!versioned && (effective === 'nearest' || (mask && effective !== 'default'))) {
    throw new TypeError('Requested sampling is unsupported by unversioned image rendering.');
  }
  return effective;
}

/**
 * Selects a passive native image or placeholder using detached metadata. The producer
 * must supply metadata for the original request; draw-time resolution and lease admission
 * remain native responsibilities. Readiness can change the returned node type.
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
    return styled(ui.image({ key: config.key, props }));
  }, (view, width, height) => unavailable === undefined
    ? styled(ui.spacer({ key: config.key, style: { width, height }, interactive: false, pointerEvents: 'none' }))
    : unavailable(view, width, height));
}

export const assetImage = Object.freeze({ present });
