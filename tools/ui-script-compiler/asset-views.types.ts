/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
import { assets, type UiAssetMetadata, type UiAssetRequest } from '../../src/main/resources/assets/combatant/ui/api/assets.js';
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
const maybe = assets.read(null);
// @ts-expect-error dimensions are logical numbers
assets.request('texture','x','16');
// @ts-expect-error metadata is not an authored request
assets.present(maybe,maybe,req=>ui.image(req));
// @ts-expect-error metadata does not carry GPU capabilities
const lease = maybe?.lease;
