/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

import type { UiAssetRequest, UiAssetMetadata, UiUnavailableAssetMetadata } from './assets.js';
import type { UiChildInput, UiNode, UiInlineStyle } from './ui.js';
import type { UiResolvedColor, UiLinearFill } from './paint.js';

/** Authored image presentation options. The key is shared by the default image/spacer;
 * a native type change can still replace retained identity. */
export type UiAssetImageOptions = Readonly<{
  key?: string;
  /** Applied to the image and the default passive placeholder. */
  style?: UiInlineStyle;
  /** For versioned texture/media-artwork images, default follows the current native provider
   * policy at draw time; legacy textures lower the observed metadata policy. Explicit filters
   * remain constraints and must agree with the snapshot and the current native provider.
   * SVG, GUI-sprite and player-head branches do not read filterMode, so non-default sampling
   * is rejected for them. */
  sampling?: 'default' | 'nearest' | 'linear';
  /** Player-head outer skin overlay switch; omitted uses the native default true.
   * Rejected for every other asset kind. */
  secondLayer?: boolean;
}> & (
  | Readonly<{ tint?: UiResolvedColor; alphaMask?: boolean; gradient?: never }>
  /** Native two-color paint. Use paint.linear with offset zero. For texture/media-artwork it
   * supplies the alpha-mask tint; for SVG it selects the native linear gradient tint paint.
   * Angle is in degrees. Nonzero offsets and simultaneous solid tint are rejected.
   * GUI-sprite and player-head reject alphaMask:true and gradient. SVG rejects alphaMask:true
   * without gradient. */
  | Readonly<{ alphaMask: true; gradient: UiLinearFill; tint?: never }>
);

/** Image presentation from detached metadata; no draw submission or resource ownership. */
export declare const assetImage: Readonly<{
  /**
   * Builds a passive native image for ready metadata of supported native image branches:
   * texture and media-artwork (versioned or unversioned texture), unversioned SVG, GUI-sprite
   * and player-head. Item metadata is not an image-node route. Unsupported kinds or options
   * are rejected rather than dropped; otherwise a passive spacer is returned.
   * Versioned images require unspecified color encoding; non-texture kinds must be unversioned.
   * `secondLayer` lowers only for ready player-head metadata.
   * @param request - Original provider request; never substitute the resolved metadata ID.
   * @param metadata - Snapshot for that request, or null when no reference exists.
   * @param options - Key, style and supported sampling/tint or alpha-mask paint policy.
   * @returns Image or spacer; the spacer reserves metadata dimensions (request dimensions for
   * null), subject to style overrides. The node types differ; an equal key alone cannot retain identity.
   * @throws TypeError if inputs or the applicable native sampling/paint policy are invalid.
   * @throws RangeError if the gradient offset is nonzero.
   */
  present(request: UiAssetRequest, metadata: UiAssetMetadata | null, options?: UiAssetImageOptions): UiNode;
  /**
   * Uses a custom placeholder in place of the default passive spacer for unavailable metadata.
   * @param request - Original provider request.
   * @param metadata - Matching snapshot, or null when no reference exists.
   * @param options - Image options; validated even when unavailable.
   * @param unavailable - Synchronous callback receiving a frozen metadata copy or null and
   * intrinsic width/height in logical UI units. Its result owns its layout, styling, identity and input policy.
   * @returns Ready image or the unchanged callback result. Readiness grants no GPU lease.
   * @throws TypeError if inputs or applicable native image policy are invalid.
   * @throws RangeError if the gradient offset is nonzero.
   */
  present<P extends UiChildInput>(request: UiAssetRequest, metadata: UiAssetMetadata | null,
    options: UiAssetImageOptions | undefined,
    unavailable: (metadata: UiUnavailableAssetMetadata | null, width: number, height: number) => P): UiNode | P;
}>;
