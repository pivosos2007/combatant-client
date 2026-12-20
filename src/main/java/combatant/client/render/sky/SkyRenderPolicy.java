/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.sky;

import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;

/** Pure visibility and water-medium policy for the Overworld dream sky. */
public final class SkyRenderPolicy {
    /** Fraction of sky radiance replaced by the surrounding water medium when submerged. */
    public static final float WATER_ATTENUATION = 0.58f;

    private SkyRenderPolicy() {}

    public static boolean shouldSkipSky(FogType fogType, boolean mobEffectBlocksSky) {
        return fogType == FogType.POWDER_SNOW || fogType == FogType.LAVA || mobEffectBlocksSky;
    }

    /** Mirrors the LevelRenderer addSkyPass guards without changing the Iris fallback path. */
    public static boolean shouldRenderCustomSky(FogType fogType, boolean mobEffectBlocksSky,
                                                DimensionType.Skybox skybox, boolean irisLoaded,
                                                boolean shaderSkyEnabled) {
        return !irisLoaded && shaderSkyEnabled && skybox == DimensionType.Skybox.OVERWORLD
                && !shouldSkipSky(fogType, mobEffectBlocksSky);
    }

    public static float mediumAttenuation(FogType fogType) {
        return fogType == FogType.WATER ? WATER_ATTENUATION : 0.0f;
    }
}
