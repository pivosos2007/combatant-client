/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { assetImage } from '../../src/main/resources/assets/combatant/ui/api/asset-image.js';
import { assets, type UiAssetMetadata } from '../../src/main/resources/assets/combatant/ui/api/assets.js';
import { paint } from '../../src/main/resources/assets/combatant/ui/api/paint.js';
import type { UiNode } from '../../src/main/resources/assets/combatant/ui/api/ui.js';

declare const metadata: UiAssetMetadata | null;
const request = assets.request('media-artwork', 'current', 24, 24);
const image: UiNode = assetImage.present(request, metadata, {sampling:'linear', tint:'#FF123456', alphaMask:true});
const fallback: UiNode | string = assetImage.present(request, metadata, undefined, (view, width) => {
  const state: 'pending' | 'absent' | 'failed' | undefined = view?.availability;
  return `${state}:${width}`;
});
const head: UiNode = assetImage.present(request, metadata, {secondLayer:false, tint:'#FF123456'});
// @ts-expect-error Raw texture handles are not image options.
assetImage.present(request, metadata, {texture: 1});
// @ts-expect-error Player-head second layer is a boolean switch.
assetImage.present(request, metadata, {secondLayer:'yes'});
// @ts-expect-error Unsupported sampling policy.
assetImage.present(request, metadata, {sampling:'anisotropic'});
// @ts-expect-error Alpha masking is boolean.
assetImage.present(request, metadata, {alphaMask:1});
void image; void fallback; void head;

const gradient = paint.linear('#ffffff','#000000',45);
assetImage.present(request,metadata,{alphaMask:true,gradient});
// @ts-expect-error Gradient requires the native alpha-mask path.
assetImage.present(request,metadata,{gradient});
// @ts-expect-error Solid tint and gradient are mutually exclusive.
assetImage.present(request,metadata,{alphaMask:true,gradient,tint:'#ffffff'});
// @ts-expect-error Solid paint is not a complete linear paint.
assetImage.present(request,metadata,{alphaMask:true,gradient:paint.solid('#ffffff')});
