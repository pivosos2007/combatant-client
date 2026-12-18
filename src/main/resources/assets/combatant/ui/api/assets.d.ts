/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiAsset, UiChildInput, UiInt64, UiNode } from "./ui.js";

export type { UiAssetKind, UiAsset } from "./ui.js";

/** Authored asset request fields consumed by UiAssetResolver; not resolved metadata, GPU handle or lease. */
export type UiAssetRef = UiAsset;


/** Canonical request fields. Construct with assets.request to validate names and
 * normalize authored dimensions; the resolver still controls admission. */
export type UiAssetRequest = Readonly<{
  /** Resolver type, including owner-registered custom types. */
  assetType: string;
  /** Original request ID, not a resolved texture ID. */
  asset: string;
  /** Nonnegative logical UI extent in binary32 precision. */
  intrinsicWidth: number;
  /** Nonnegative logical UI extent in binary32 precision. */
  intrinsicHeight: number;
}>;
/** Kind of the resolved native reference, independent of the requested provider name. */
export type UiResolvedAssetKind = "texture" | "gui-sprite" | "svg" | "player-head" | "media-artwork" | "item";
/** Producer-reported availability at snapshot time, not draw-time residency. */
export type UiAssetAvailability = "ready" | "pending" | "absent" | "failed";
type UiAssetMetadataFields = Readonly<{
  kind: UiResolvedAssetKind;
  /** Resolved ID; use the original request for drawing through scoped providers. */
  id: string;
  /** Exact finite nonnegative native float values. */
  intrinsicWidth: number;
  intrinsicHeight: number;
  /** Nonnegative exact owner/registration version reported by the producer. */
  generation: UiInt64;
  /** Nonnegative exact content revision reported by the producer. */
  revision: UiInt64;
  /** Observed provider sampling policy; actual draw admission is native. */
  sampling: "default" | "nearest" | "linear";
  /** Observed encoding, not permission to sample with that encoding. */
  colorEncoding: "unspecified" | "srgb" | "linear";
}>;
/** Reference reported ready; this does not retain or pin its GPU backing. */
export type UiReadyAssetMetadata = UiAssetMetadataFields & Readonly<{ availability: "ready" }>;
/** Reference exists but was not ready at publication. Distinct from null (no reference). */
export type UiUnavailableAssetMetadata = UiAssetMetadataFields & Readonly<{ availability: Exclude<UiAssetAvailability, "ready"> }>;
/** Detached metadata only; availability narrows the ready/unavailable presentation branch. */
export type UiAssetMetadata = UiReadyAssetMetadata | UiUnavailableAssetMetadata;

export declare const assets: Readonly<{
  /** Constructs immutable request fields, preserving nonblank native IDs.
   * @param type resolver/provider name
   * @param id original request identifier
   * @param width nonnegative logical extent, default 16
   * @param height nonnegative logical extent, default width
   * @returns request with dimensions rounded to binary32
   * @throws TypeError for blank names or invalid dimensions
   */
  request(type: string, id: string, width?: number, height?: number): UiAssetRequest;
  /** Validates known own enumerable scalar data fields without freezing or copying
   * the record. Additional fields are not inspected. Null means no reference.
   * @throws TypeError for malformed metadata
   */
  read(value: unknown): UiAssetMetadata | null;
  /**
   * Selects exactly one synchronous branch after validation. The producer must
   * supply metadata for this request; no ownership check or GPU pin occurs here.
   * The ready callback receives the original request and a frozen metadata copy.
   * @returns the callback result, or a passive spacer sized from metadata (request size if null)
   * @throws TypeError for invalid request, metadata or callback; callback failures propagate.
   */
  present<R extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    ready: (request: UiAssetRequest, metadata: UiReadyAssetMetadata) => R): R | UiNode;
  /** Custom unavailable branch receives a frozen metadata copy or null and the
   * selected logical width/height. Its result is returned unchanged. The callback
   * is not invoked for ready metadata, and errors do not trigger another branch. */
  present<R extends UiChildInput, P extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    ready: (request: UiAssetRequest, metadata: UiReadyAssetMetadata) => R,
    unavailable: (metadata: UiUnavailableAssetMetadata | null, width: number, height: number) => P): R | P;
}>;
