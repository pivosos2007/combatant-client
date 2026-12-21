/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.fog;

import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.world.level.material.FogType;

/** Pure routing for WorldTweaks fog overrides shared by renderer and environment mixins. */
public final class FogControlPolicy {
    public enum LiquidRoute { VANILLA, DISABLE, MODIFY }

    private FogControlPolicy() {}

    public static boolean isLiquidFog(FogType fogType) {
        return fogType == FogType.WATER || fogType == FogType.LAVA || fogType == FogType.POWDER_SNOW;
    }

    /**
     * Liquid environments run before atmospheric fog and own medium-specific state. A checked
     * liquid disable must stay reachable even when the generic Fog modify range is enabled.
     */
    public static LiquidRoute liquidRoute(boolean fogControlEnabled, boolean fogModifyEnabled,
                                          boolean liquidFogDisabled) {
        if (!fogControlEnabled) return LiquidRoute.VANILLA;
        if (liquidFogDisabled) return LiquidRoute.DISABLE;
        if (fogModifyEnabled) return LiquidRoute.MODIFY;
        return LiquidRoute.VANILLA;
    }

    /**
     * Custom fog color describes atmospheric fog. Liquid environments keep their biome-defined
     * color so water/lava/powder snow are not flattened into the atmospheric palette.
     */
    public static boolean shouldApplyCustomFogColor(FogType fluidInCamera, boolean fogControlEnabled,
                                                    boolean fogModifyEnabled) {
        return fogControlEnabled && fogModifyEnabled && !isLiquidFog(fluidInCamera);
    }

    public static boolean suppressWaterSkyMedium(FogType fogType, boolean fogControlEnabled,
                                                  boolean liquidFogDisabled) {
        return fogType == FogType.WATER && fogControlEnabled && liquidFogDisabled;
    }

    public static void disableLiquidFog(FogData data, float viewDistance) {
        if (data == null) return;
        float far = Math.max(viewDistance, 16.0f);
        data.environmentalStart = far;
        data.environmentalEnd = far;
        data.renderDistanceStart = far;
        data.renderDistanceEnd = far;
        data.skyEnd = far;
        data.cloudEnd = far;
    }

    public static void applyModifiedFog(FogData data, int startBlocks, int endBlocks) {
        if (data == null) return;
        float start = Math.max(0.0f, startBlocks);
        float end = Math.max(start + 1.0f, endBlocks);
        data.environmentalStart = start;
        data.environmentalEnd = end;
        data.renderDistanceStart = start;
        data.renderDistanceEnd = end;
        data.skyEnd = end;
        data.cloudEnd = end;
    }
}
