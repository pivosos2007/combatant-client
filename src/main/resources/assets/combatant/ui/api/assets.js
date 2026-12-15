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

/** Tests authored nonnegative sizes before binary32 conversion; positive underflow is accepted. */
function dimension(value) {
  return typeof value === 'number' && value >= 0 && Number.isFinite(Math.fround(value));
}

// UiScriptAssetViews publishes Java float fields. A detached snapshot must
// carry their exact binary32 values; authored requests can still be rounded.
function metadataDimension(value) {
  return typeof value === 'number' && value >= 0 && Number.isFinite(value) && Math.fround(value) === value;
}

/** Tests nonnegative signed-i64 metadata in either exact transport representation. */
function version(value) {
  return typeof value === 'number' ? Number.isSafeInteger(value) && value >= 0
    : typeof value === 'bigint' && value >= 0n && value <= MAX_I64;
}

/**
 * Constructs frozen request props for the native resolver. Custom provider names
 * are accepted without resolving or registering them. IDs are preserved verbatim.
 * @param {string} type nonblank resolver type
 * @param {string} id nonblank original request ID
 * @param {number} [width=16] nonnegative logical UI extent, rounded to binary32
 * @param {number} [height=width] logical UI extent, rounded to binary32
 * @returns {object} immutable request fields, not a resolved resource or lease
 * @throws {TypeError} if a name is blank or a dimension is negative/nonfinite after rounding
 */
function request(type, id, width = 16, height = width) {
  if (!nonblank(type) || !nonblank(id) || !dimension(width) || !dimension(height)) {
    throw new TypeError('Invalid UI asset request.');
  }
  return Object.freeze({ assetType: type, asset: id,
    intrinsicWidth: Math.fround(width) || 0, intrinsicHeight: Math.fround(height) || 0 });
}

/** Validates the nine known scalar metadata fields, including exact dimensions
 * and nonnegative i64 versions. Additional fields are not inspected.
 * Returns the input alias, or a frozen copy of known fields when snapshot is true;
 * null is preserved. Invalid fields throw before any presentation callback. */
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

/**
 * Validates detached metadata from the native producer.
 * @param {unknown} value metadata record, or null when no reference exists
 * @returns {object|null} the original record (not frozen here), or null
 * @throws {TypeError} if a required field is missing, malformed or an accessor
 */
function read(value) {
  return readMetadata(value, false);
}

/**
 * Selects a presentation synchronously after validating the supplied request and metadata.
 * The producer must pair metadata with its original request; this function cannot
 * verify that association or acquire GPU resources. Ready metadata is an observation
 * rather than a guarantee of later residency.
 * @param {object} requestProps original request fields, passed by reference to ready
 * @param {object|null} metadata detached native observation, or null for no reference
 * @param {Function} ready called with the original request and frozen metadata copy
 * @param {Function} [unavailable] called with a frozen copy or null and logical dimensions
 * @returns {*} the selected callback result, or a passive spacer sized from the
 * observed intrinsic extents (request extents when metadata is null)
 * @throws {TypeError} for invalid callbacks, request fields or metadata
 * Callback exceptions propagate; there is no fallback retry.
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

/** Detached request and presentation helpers; native resolution owns resource lifetime. */
export const assets = Object.freeze({ request, read, present });
