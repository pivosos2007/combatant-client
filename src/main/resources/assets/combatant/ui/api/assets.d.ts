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


/** Use assets.request to validate IDs and round authored dimensions to native float precision. */
export type UiAssetRequest = Readonly<{
  assetType: string;
  asset: string;
  intrinsicWidth: number;
  intrinsicHeight: number;
}>;
export type UiResolvedAssetKind = "texture" | "gui-sprite" | "svg" | "player-head" | "media-artwork" | "item";
export type UiAssetAvailability = "ready" | "pending" | "absent" | "failed";
type UiAssetMetadataFields = Readonly<{
  kind: UiResolvedAssetKind;
  /** Resolved ID; use the original request for drawing through scoped providers. */
  id: string;
  /** Exact finite nonnegative native float values. */
  intrinsicWidth: number;
  intrinsicHeight: number;
  generation: UiInt64;
  revision: UiInt64;
  sampling: "default" | "nearest" | "linear";
  colorEncoding: "unspecified" | "srgb" | "linear";
}>;
export type UiReadyAssetMetadata = UiAssetMetadataFields & Readonly<{ availability: "ready" }>;
export type UiUnavailableAssetMetadata = UiAssetMetadataFields & Readonly<{ availability: Exclude<UiAssetAvailability, "ready"> }>;
/** Detached metadata only; availability narrows the ready/unavailable presentation branch. */
export type UiAssetMetadata = UiReadyAssetMetadata | UiUnavailableAssetMetadata;

export declare const assets: Readonly<{
  request(type: string, id: string, width?: number, height?: number): UiAssetRequest;
  /** Validates own enumerable data fields and returns the original record. Null means no reference. */
  read(value: unknown): UiAssetMetadata | null;
  /**
   * The producer must supply metadata for this request. Callbacks receive a frozen copy of
   * the validated metadata fields; the ready callback receives the original request.
   * Draw-time resolution still belongs to the native renderer. Default placeholder is a passive spacer.
   */
  present<R extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    ready: (request: UiAssetRequest, metadata: UiReadyAssetMetadata) => R): R | UiNode;
  present<R extends UiChildInput, P extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    ready: (request: UiAssetRequest, metadata: UiReadyAssetMetadata) => R,
    unavailable: (metadata: UiUnavailableAssetMetadata | null, width: number, height: number) => P): R | P;
}>;
