/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import { ui } from "./ui.js";

const KINDS = new Set(['texture', 'gui-sprite', 'svg', 'player-head', 'media-artwork', 'item']);
const AVAILABILITY = new Set(['ready', 'pending', 'absent', 'failed']);
const SAMPLING = new Set(['default', 'nearest', 'linear']);
const ENCODING = new Set(['unspecified', 'srgb', 'linear']);
const MAX_I64 = (1n << 63n) - 1n;

// Java String.isBlank()/Character.isWhitespace, not ECMAScript trim().
// In particular U+001C–U+001F are whitespace; NBSP and the other no-break
// spaces are not. Preserve the exact ID rather than normalizing it.
const NATIVE_NONBLANK = /[^\u0009-\u000D\u001C-\u0020\u1680\u2000-\u2006\u2008-\u200A\u2028\u2029\u205F\u3000]/u;

function nonblank(value) {
  return typeof value === 'string' && NATIVE_NONBLANK.test(value);
}

function record(value) {
  if (value === null || typeof value !== 'object') return false;
  const prototype = Object.getPrototypeOf(value);
  return prototype === Object.prototype || prototype === null;
}

// Observe scalar fields through the existing dependency tracker, without enumerating
// the record or invoking an authored accessor.
function dataField(value, key) {
  const descriptor = Object.getOwnPropertyDescriptor(value, key);
  if (!descriptor || !descriptor.enumerable || !Object.hasOwn(descriptor, 'value')) {
    throw new TypeError('Expected detached UI asset field: ' + key);
  }
  const observed = Reflect.get(value, key);
  if (!Object.is(observed, descriptor.value)) {
    throw new TypeError('Inconsistent detached UI asset field: ' + key);
  }
  return observed;
}

function dimension(value) {
  return typeof value === 'number' && value >= 0 && Number.isFinite(Math.fround(value));
}

// UiScriptAssetViews publishes Java float fields. A detached snapshot must
// carry their exact binary32 values; authored requests can still be rounded.
function metadataDimension(value) {
  return typeof value === 'number' && value >= 0 && Number.isFinite(value) && Math.fround(value) === value;
}

function version(value) {
  return typeof value === 'number' ? Number.isSafeInteger(value) && value >= 0
    : typeof value === 'bigint' && value >= 0n && value <= MAX_I64;
}

/** Request props for the existing resolver, including registered custom provider types. */
function request(type, id, width = 16, height = width) {
  if (!nonblank(type) || !nonblank(id) || !dimension(width) || !dimension(height)) {
    throw new TypeError('Invalid UI asset request.');
  }
  return Object.freeze({ assetType: type, asset: id,
    intrinsicWidth: Math.fround(width) || 0, intrinsicHeight: Math.fround(height) || 0 });
}

function readMetadata(value, snapshot) {
  if (value === null) return null;
  if (!record(value)) throw new TypeError('Invalid detached UI asset metadata.');
  const kind = dataField(value, 'kind'), id = dataField(value, 'id');
  const availability = dataField(value, 'availability');
  const intrinsicWidth = dataField(value, 'intrinsicWidth'), intrinsicHeight = dataField(value, 'intrinsicHeight');
  const generation = dataField(value, 'generation'), revision = dataField(value, 'revision');
  const sampling = dataField(value, 'sampling'), colorEncoding = dataField(value, 'colorEncoding');
  if (!KINDS.has(kind) || !nonblank(id) || !AVAILABILITY.has(availability) ||
      !metadataDimension(intrinsicWidth) || !metadataDimension(intrinsicHeight) ||
      !version(generation) || !version(revision) ||
      !SAMPLING.has(sampling) || !ENCODING.has(colorEncoding)) {
    throw new TypeError('Invalid detached UI asset metadata.');
  }
  return snapshot ? Object.freeze({ kind, id, availability, intrinsicWidth, intrinsicHeight,
    generation, revision, sampling, colorEncoding }) : value;
}

/** A producer supplies null for no reference, or detached UiScriptAssetViews metadata. */
function read(value) {
  return readMetadata(value, false);
}

/**
 * Selects presentation from the supplied snapshot, invoking exactly one branch.
 * The ready renderer uses the original request captured by the caller, not metadata.id.
 * The default unavailable presentation reserves the observed intrinsic size (or the
 * request size when no reference exists). READY does not promise later GPU residency.
 */
function present(requestProps, metadata, ready, unavailable) {
  if (typeof ready !== 'function' || (unavailable !== undefined && typeof unavailable !== 'function')) {
    throw new TypeError('Asset presentation requires a ready renderer and optional placeholder renderer.');
  }
  if (!record(requestProps)) throw new TypeError('Asset presentation requires canonical request props.');
  const type = dataField(requestProps, 'assetType'), id = dataField(requestProps, 'asset');
  const requestWidth = dataField(requestProps, 'intrinsicWidth');
  const requestHeight = dataField(requestProps, 'intrinsicHeight');
  if (!nonblank(type) || !nonblank(id) || !dimension(requestWidth) || !dimension(requestHeight)) {
    throw new TypeError('Asset presentation requires canonical request props.');
  }
  const view = readMetadata(metadata, true);
  if (view?.availability === 'ready') return ready(requestProps, view);
  const width = view === null ? Math.fround(requestWidth) || 0 : view.intrinsicWidth;
  const height = view === null ? Math.fround(requestHeight) || 0 : view.intrinsicHeight;
  if (unavailable !== undefined) return unavailable(view, width, height);
  return ui.spacer({ style: { width, height }, interactive: false, pointerEvents: 'none' });
}

export const assets = Object.freeze({ request, read, present });
