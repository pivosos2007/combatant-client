/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.sky;

import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;

/** Visibility and camera-medium policy for the custom Overworld sky. */
public final class SkyRenderPolicy {
    /**
     * Vanilla sky disc radius passed to {@code fog_spherical_distance(Position)}; the water fog
     * end is far below this for every vanilla water-fog visibility, so {@code sky.fsh}'s
     * {@code apply_fog(..., FogSkyEnd, FogColor)} saturates to one and replaces the whole disc
     * with the flat water fog colour.
     */
    public static final float SKY_DISC_RADIUS = 512.0f;
    /** Default {@code WaterFogEnvironment.environmentalEnd} when no camera fog data is available. */
    public static final float DEFAULT_WATER_SKY_END = 96.0f;
    /**
     * Fog-distance scale used to turn the active water fog end into a bounded sky attenuation.
     * Shorter visible distance attenuates more, but the clamp keeps authored sky radiance visible.
     */
    public static final float WATER_SKY_FOG_SCALE = 56.0f;
    public static final float MAX_WATER_ATTENUATION = 0.72f;

    /** Current target for the vanilla SkyRenderer output, decided without binding GPU handles. */
    public enum VanillaSkyTargetRoute { MSAA_OVERRIDE, HDR_SCENE, STORED }

    /** Frame-graph owner of the sky background for the current camera state. */
    public enum SkyPassChoice { VANILLA, CUSTOM }

    private SkyRenderPolicy() {}

    public static boolean shouldProvideSkyRenderer(boolean irisLoaded, boolean skyRendererPresent) {
        return !irisLoaded && !skyRendererPresent;
    }

    /**
     * Vanilla sky must land on the same attachment as the LevelRenderer clear/main/HDR-present
     * scene. Without MSAA, an HDR-active frame keeps the world in HdrScene.target(), while the
     * stored SkyRenderer target is the raw SDR main target that HdrScene.present() overwrites.
     */
    public static VanillaSkyTargetRoute vanillaSkyTargetRoute(boolean hasMsaaOverride,
                                                               boolean hdrActive, boolean irisLoaded) {
        if (hasMsaaOverride) return VanillaSkyTargetRoute.MSAA_OVERRIDE;
        if (!irisLoaded && hdrActive) return VanillaSkyTargetRoute.HDR_SCENE;
        return VanillaSkyTargetRoute.STORED;
    }

    public static void restoreWaterSky(CameraRenderState camera, boolean blindness, boolean darkness) {
        if (camera.fogType == FogType.WATER && !blindness && !darkness) {
            camera.entityRenderState.doesMobEffectBlockSky = false;
        }
    }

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

    /**
     * The vanilla sky may only be cancelled when the custom pass has valid camera matrices and
     * concrete fog state. Otherwise the vanilla pass remains responsible for the background.
     */
    public static boolean canRenderCustomSky(FogType fogType, boolean mobEffectBlocksSky,
                                             DimensionType.Skybox skybox, boolean irisLoaded,
                                             boolean shaderSkyEnabled, boolean cameraMatricesValid,
                                             boolean viewDeterminantValid, boolean projectionDeterminantValid) {
        return shouldRenderCustomSky(fogType, mobEffectBlocksSky, skybox, irisLoaded, shaderSkyEnabled)
                && cameraMatricesValid && viewDeterminantValid && projectionDeterminantValid;
    }

    public static SkyPassChoice skyPassChoice(FogType fogType, boolean mobEffectBlocksSky,
                                              DimensionType.Skybox skybox, boolean irisLoaded,
                                              boolean shaderSkyEnabled, boolean cameraMatricesValid,
                                              boolean viewDeterminantValid, boolean projectionDeterminantValid) {
        return canRenderCustomSky(fogType, mobEffectBlocksSky, skybox, irisLoaded, shaderSkyEnabled,
                cameraMatricesValid, viewDeterminantValid, projectionDeterminantValid)
                ? SkyPassChoice.CUSTOM : SkyPassChoice.VANILLA;
    }

    /** Matches Minecraft 26.3 fog.glsl {@code linear_fog_value}. */
    public static float linearFogValue(float vertexDistance, float fogStart, float fogEnd) {
        if (vertexDistance <= fogStart) return 0.0f;
        if (vertexDistance >= fogEnd) return 1.0f;
        return (vertexDistance - fogStart) / (fogEnd - fogStart);
    }

    /**
     * Vanilla sky.fsh applies fog at the sky disc distance with start {@code 0.0} and end
     * {@code FogSkyEnd}. Under water that span is far below the 512-block disc radius.
     */
    public static float vanillaSkyFogCoverage(float skyDiscRadius, float skyFogEnd) {
        return linearFogValue(skyDiscRadius, 0.0f, skyFogEnd);
    }

    /**
     * Fraction of authored sky radiance replaced by the water fog colour. The value follows
     * the active water fog end instead of a fixed medium constant; non-water cameras leave the
     * sky untouched and the ceiling preserves a visible share of the custom sky.
     */
    public static float waterSkyAttenuation(FogType fogType, float skyFogEnd, boolean suppressWaterMedium) {
        if (fogType != FogType.WATER || suppressWaterMedium) return 0.0f;
        float visibility = Float.isFinite(skyFogEnd) && skyFogEnd > 1.0e-3f
                ? skyFogEnd : DEFAULT_WATER_SKY_END;
        return Math.min(MAX_WATER_ATTENUATION, WATER_SKY_FOG_SCALE / visibility);
    }
}
