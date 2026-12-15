/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiAssetRequest, UiAssetMetadata, UiUnavailableAssetMetadata } from './assets.js';
import type { UiChildInput, UiNode, UiInlineStyle } from './ui.js';
import type { UiResolvedColor } from './paint.js';

export type UiAssetImageOptions = Readonly<{
  key?: string;
  /** Applied to the image and the default passive placeholder. */
  style?: UiInlineStyle;
  /** Default inherits the metadata policy. Unsupported explicit filters are rejected. */
  sampling?: 'default' | 'nearest' | 'linear';
  tint?: UiResolvedColor;
  alphaMask?: boolean;
}>;

export declare const assetImage: Readonly<{
  /**
   * Renders texture snapshots or versioned media-artwork through native image resolution.
   * Metadata must belong to the supplied request. An unavailable snapshot produces a
   * passive spacer with intrinsic dimensions. No GPU residency or lease is granted by
   * readiness. The image and default placeholder have different native node types.
   */
  present(request: UiAssetRequest, metadata: UiAssetMetadata | null, options?: UiAssetImageOptions): UiNode;
  /** A custom placeholder owns its own layout, styling and identity. */
  present<P extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    options: UiAssetImageOptions | undefined,
    unavailable: (metadata: UiUnavailableAssetMetadata | null, width: number, height: number) => P): UiNode | P;
}>;
