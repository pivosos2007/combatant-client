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


export type UiAssetRequest = Readonly<{
  assetType: string;
  asset: string;
  intrinsicWidth: number;
  intrinsicHeight: number;
}>;
export type UiResolvedAssetKind = "texture" | "gui-sprite" | "svg" | "player-head" | "media-artwork" | "item";
export type UiAssetAvailability = "ready" | "pending" | "absent" | "failed";
export type UiAssetMetadata = Readonly<{
  kind: UiResolvedAssetKind;
  /** Resolved ID; use the original request for drawing through scoped providers. */
  id: string;
  intrinsicWidth: number;
  intrinsicHeight: number;
  availability: UiAssetAvailability;
  generation: UiInt64;
  revision: UiInt64;
  sampling: "default" | "nearest" | "linear";
  colorEncoding: "unspecified" | "srgb" | "linear";
}>;
export type UiReadyAssetMetadata = UiAssetMetadata & Readonly<{ availability: "ready" }>;
export type UiUnavailableAssetMetadata = UiAssetMetadata & Readonly<{ availability: Exclude<UiAssetAvailability, "ready"> }>;

export declare const assets: Readonly<{
  request(type: string, id: string, width?: number, height?: number): UiAssetRequest;
  /** Checks detached metadata. Null means no reference, not a pending reference. */
  read(value: unknown): UiAssetMetadata | null;
  /**
   * The producer must supply metadata for this request. Branch selection is snapshot-based;
   * draw-time resolution still belongs to the native renderer. Default placeholder is a passive spacer.
   */
  present<R extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    ready: (request: UiAssetRequest, metadata: UiReadyAssetMetadata) => R): R | UiNode;
  present<R extends UiChildInput, P extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    ready: (request: UiAssetRequest, metadata: UiReadyAssetMetadata) => R,
    unavailable: (metadata: UiUnavailableAssetMetadata | null, width: number, height: number) => P): R | P;
}>;
