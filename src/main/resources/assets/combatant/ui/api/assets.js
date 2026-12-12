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

function nonblank(value) {
  return typeof value === 'string' && value.trim().length > 0;
}

function dimension(value) {
  return typeof value === 'number' && value >= 0 && Number.isFinite(Math.fround(value));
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

/** A producer supplies null for no reference, or detached UiScriptAssetViews metadata. */
function read(value) {
  if (value === null) return null;
  if (typeof value !== 'object' || Array.isArray(value) || !KINDS.has(value.kind) ||
      typeof value.id !== 'string' || value.id.length === 0 || !AVAILABILITY.has(value.availability) ||
      !dimension(value.intrinsicWidth) || !dimension(value.intrinsicHeight) ||
      !version(value.generation) || !version(value.revision) ||
      !SAMPLING.has(value.sampling) || !ENCODING.has(value.colorEncoding)) {
    throw new TypeError('Invalid detached UI asset metadata.');
  }
  return value;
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
  if (requestProps === null || typeof requestProps !== 'object' ||
      !nonblank(requestProps.assetType) || !nonblank(requestProps.asset) ||
      !dimension(requestProps.intrinsicWidth) || !dimension(requestProps.intrinsicHeight)) {
    throw new TypeError('Asset presentation requires canonical request props.');
  }
  const view = read(metadata);
  if (view?.availability === 'ready') return ready(requestProps, view);
  const width = view === null ? requestProps.intrinsicWidth : view.intrinsicWidth;
  const height = view === null ? requestProps.intrinsicHeight : view.intrinsicHeight;
  if (unavailable !== undefined) return unavailable(view, width, height);
  return ui.spacer({ style: { width, height }, interactive: false, pointerEvents: 'none' });
}

export const assets = Object.freeze({ request, read, present });
