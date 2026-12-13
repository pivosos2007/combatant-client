/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { assets, type UiAssetMetadata, type UiAssetRequest, type UiReadyAssetMetadata, type UiUnavailableAssetMetadata } from '../../src/main/resources/assets/combatant/ui/api/assets.js';
import { ui, type UiRenderContext, type UiChildInput } from '../../src/main/resources/assets/combatant/ui/api/ui.js';
const request: UiAssetRequest = assets.request('custom-provider','video:current',24,32);
export function render(ctx: UiRenderContext<{image: UiAssetMetadata|null}>): UiChildInput {
  return assets.present(request, ctx.props.image, (req, meta) => {
    const ready: 'ready' = meta.availability;
    return ui.image({...req,intrinsicWidth:meta.intrinsicWidth,intrinsicHeight:meta.intrinsicHeight});
  }, (meta,w,h) => {
    const state: 'pending'|'absent'|'failed'|undefined = meta?.availability;
    return ui.spacer({style:{width:w,height:h}});
  });
}
function readAvailability(input: unknown) {
  const metadata = assets.read(input);
  if (metadata?.availability === 'ready') {
    const ready: UiReadyAssetMetadata = metadata;
    // @ts-expect-error a ready asset is not an unavailable asset
    const wrong: UiUnavailableAssetMetadata = metadata;
    return ready;
  }
  if (metadata !== null) {
    const unavailable: UiUnavailableAssetMetadata = metadata;
    // @ts-expect-error unavailable metadata cannot be passed as ready
    const wrong: UiReadyAssetMetadata = metadata;
    return unavailable;
  }
  return null;
}
void readAvailability;
const maybe = assets.read(null);
// @ts-expect-error dimensions are logical numbers
assets.request('texture','x','16');
// @ts-expect-error metadata is not an authored request
assets.present(maybe,maybe,req=>ui.image(req));
// @ts-expect-error metadata does not carry GPU capabilities
const lease = maybe?.lease;
