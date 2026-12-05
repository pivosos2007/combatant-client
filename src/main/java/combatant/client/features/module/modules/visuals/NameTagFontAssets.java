/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.render.engine.text.FontFace;
import combatant.client.util.resources.asset.FontAsset;
import combatant.client.util.resources.asset.FontCatalog;

@FontCatalog(namespace = "combatant", root = "font")
public enum NameTagFontAssets {
    @FontAsset(value = "msdf/nametag_heart.json", family = "NameTagHeart", atlasOnly = true, prewarm = true, order = 180, purpose = FontFace.Purpose.SYMBOL)
    HEART;

}
