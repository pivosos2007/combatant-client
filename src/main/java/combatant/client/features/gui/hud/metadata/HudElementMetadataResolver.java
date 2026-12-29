/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud.metadata;

import combatant.client.features.gui.hud.HudElementInfo;
import combatant.client.features.gui.hud.HudElementRegister;
import combatant.client.render.engine.hud.HudAnchor;
import combatant.client.render.engine.hud.HudPlacement;
import combatant.client.render.engine.hud.HudRenderSpace;

/** Reflection boundary for HUD element annotations. */
public final class HudElementMetadataResolver {
    private HudElementMetadataResolver() { }

    public static HudElementMetadata resolveOrNull(Class<?> type) {
        HudElementInfo info = type.getAnnotation(HudElementInfo.class);
        if (info == null) return null;
        HudPlacementMetadata placement = resolvePlacement(type);
        return new HudElementMetadata(info.id(), info.displayName(), info.description(),
                info.enabledByDefault(), info.order(), placement.anchor(), placement.renderSpace());
    }

    public static HudPlacementMetadata resolvePlacement(Class<?> type) {
        HudPlacement placement = type.getAnnotation(HudPlacement.class);
        return placement == null
                ? new HudPlacementMetadata(HudAnchor.AFTER_SUBTITLES, HudRenderSpace.UNSCALED_LOGICAL)
                : new HudPlacementMetadata(placement.value(), placement.space());
    }

    public static HudElementMetadata require(Class<?> type) {
        HudElementMetadata metadata = resolveOrNull(type);
        if (metadata == null) {
            throw new IllegalStateException(type.getName() + " must be annotated with @HudElementInfo");
        }
        return metadata;
    }

    public static Integer orderOf(Class<?> type) {
        HudElementInfo info = type.getAnnotation(HudElementInfo.class);
        if (info != null) return info.order();
        HudElementRegister register = type.getAnnotation(HudElementRegister.class);
        return register == null ? null : register.order();
    }
}
