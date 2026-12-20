/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.sky;

import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

final class SkyWaterCompositionTest {
    private static final float[] SKY = {0.25f, 0.50f, 1.00f};
    private static final float[] WATER_FOG = {0.02f, 0.12f, 0.25f};
    private static final float[] WATER_SURFACE = {0.05f, 0.20f, 0.35f};

    @Test
    void vanillaSkyFogContractReplacesTheWholeSkyDiscWithWaterFogUnderwater() {
        // Minecraft 26.3 sky.fsh calls apply_fog at the sky disc distance (built at 512 blocks)
        // with 0.0..FogSkyEnd. WaterFogEnvironment sets FogSkyEnd = environmentalEnd, which is
        // <= 96 blocks. fog.glsl linear_fog_value therefore saturates to 1 and returns FogColor,
        // erasing any authored sky colour if the vanilla pass owns the background.
        float[] vanillaWaterSky = vanillaSkyPass(SKY, 96.0f, WATER_FOG);
        assertArrayEquals(WATER_FOG, vanillaWaterSky, 1.0e-6f);
        assertArrayEquals(WATER_FOG, vanillaSkyPass(SKY, 24.0f, WATER_FOG), 1.0e-6f);
        assertEquals(1.0f, SkyRenderPolicy.vanillaSkyFogCoverage(
                SkyRenderPolicy.SKY_DISC_RADIUS, 96.0f));
        assertEquals(1.0f, SkyRenderPolicy.vanillaSkyFogCoverage(
                SkyRenderPolicy.SKY_DISC_RADIUS, 24.0f));
        assertTrue(SkyRenderPolicy.vanillaSkyFogCoverage(
                SkyRenderPolicy.SKY_DISC_RADIUS, 1024.0f) < 1.0f);
    }

    @Test
    void waterKeepsCustomSkyEnabledWithAttenuationInsteadOfSkippingOrClearing() {
        assertFalse(SkyRenderPolicy.shouldSkipSky(FogType.WATER, false));
        assertTrue(SkyRenderPolicy.shouldRenderCustomSky(FogType.WATER, false,
                DimensionType.Skybox.OVERWORLD, false, true));
        float attenuation = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, 96.0f, false);
        assertTrue(attenuation > 0.0f);
        assertTrue(attenuation < 1.0f, "Underwater sky must stay visible, not become flat fog");
        assertEquals(SkyRenderPolicy.WATER_SKY_FOG_SCALE / 96.0f, attenuation, 1.0e-6f);
        // Dry camera does not alter authored sky radiance.
        assertEquals(0.0f, SkyRenderPolicy.waterSkyAttenuation(FogType.ATMOSPHERIC, 96.0f, false));
        assertEquals(0.0f, SkyRenderPolicy.waterSkyAttenuation(FogType.NONE, 96.0f, false));
        assertArrayEquals(SKY, customSkyPass(SKY, FogType.ATMOSPHERIC, 96.0f, WATER_FOG), 0.0f);
    }

    @Test
    void customWaterCompositionFollowsFogSkyEndAndPreservesBackgroundThroughWaterPass() {
        float defaultVisibility = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, 96.0f, false);
        float shortVisibility = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, 24.0f, false);
        float longVisibility = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, 512.0f, false);
        assertTrue(shortVisibility > defaultVisibility,
                "Shorter water visibility must attenuate the sky more");
        assertTrue(longVisibility < defaultVisibility,
                "Longer water visibility must attenuate the sky less");
        assertTrue(shortVisibility < 1.0f, "Even dense water keeps authored sky visible");
        assertEquals(defaultVisibility, SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, Float.NaN, false),
                0.0f, "Missing fog data falls back to default water visibility");

        float[] customWaterSky = customSkyPass(SKY, FogType.WATER, 96.0f, WATER_FOG);
        assertArrayEquals(mix(SKY, WATER_FOG, defaultVisibility), customWaterSky, 1.0e-6f);
        assertFalse(java.util.Arrays.equals(WATER_FOG, customWaterSky),
                "Custom sky must not collapse to flat water fog");
        assertFalse(java.util.Arrays.equals(SKY, customWaterSky),
                "Custom sky must still honour underwater visibility attenuation");

        // Pass order: clear -> sky pass -> opaque/water translucency loads the existing color.
        // Water composition must blend over the custom sky, never replace it with an empty frame.
        float[] waterOverCustom = mix(customWaterSky, WATER_SURFACE, 0.40f);
        float[] waterOverVanilla = mix(vanillaSkyPass(SKY, 96.0f, WATER_FOG), WATER_SURFACE, 0.40f);
        assertTrue(waterOverCustom[2] > waterOverVanilla[2] + 0.05f,
                "Custom sky radiance must survive the later water load/blend pass");
        assertTrue(waterOverCustom[0] > 0.04f && waterOverCustom[1] > 0.12f,
                "Underwater frame must retain sky color instead of an empty fog-only background");
    }

    @Test
    void vanillaSkyFallbackStaysOnTheHdrSceneTargetInsteadOfBeingOverwrittenByFogPresent() {
        assertEquals(SkyRenderPolicy.VanillaSkyTargetRoute.HDR_SCENE,
                SkyRenderPolicy.vanillaSkyTargetRoute(false, true, false));
        assertEquals(SkyRenderPolicy.VanillaSkyTargetRoute.MSAA_OVERRIDE,
                SkyRenderPolicy.vanillaSkyTargetRoute(true, true, false));
        assertEquals(SkyRenderPolicy.VanillaSkyTargetRoute.STORED,
                SkyRenderPolicy.vanillaSkyTargetRoute(false, false, false));
        assertEquals(SkyRenderPolicy.VanillaSkyTargetRoute.STORED,
                SkyRenderPolicy.vanillaSkyTargetRoute(false, true, true));

        // Clear -> sky -> opaque/water load -> HdrScene.present order. Under water the HDR clear
        // colour is the linearised water fog colour. If SkyRenderer still writes the stored raw
        // SDR main target, present copies the fog-only HDR scene over it and the sky vanishes.
        float[] hdrScene = WATER_FOG.clone();
        float[] rawMain = SKY.clone();
        float[] legacyPresent = hdrScene.clone();
        assertArrayEquals(WATER_FOG, legacyPresent, 1.0e-6f,
                "raw-main sky is overwritten by the fog-coloured HDR scene");
        assertNotEquals(rawMain[2], legacyPresent[2]);

        var route = SkyRenderPolicy.vanillaSkyTargetRoute(false, true, false);
        if (route == SkyRenderPolicy.VanillaSkyTargetRoute.HDR_SCENE) hdrScene = SKY.clone();
        float[] fixedPresent = hdrScene.clone();
        assertArrayEquals(SKY, fixedPresent, 1.0e-6f,
                "routing SkyRenderer into HdrScene.target preserves the sky through present");
    }

    @Test
    void powderSnowLavaMobEffectDimensionsAndIrisKeepExistingPolicy() {
        assertTrue(SkyRenderPolicy.shouldSkipSky(FogType.POWDER_SNOW, false));
        assertTrue(SkyRenderPolicy.shouldSkipSky(FogType.LAVA, false));
        assertTrue(SkyRenderPolicy.shouldSkipSky(FogType.WATER, true));
        assertFalse(SkyRenderPolicy.shouldRenderCustomSky(FogType.WATER, true,
                DimensionType.Skybox.OVERWORLD, false, true));
        assertFalse(SkyRenderPolicy.shouldRenderCustomSky(FogType.WATER, false,
                DimensionType.Skybox.NONE, false, true));
        assertFalse(SkyRenderPolicy.shouldRenderCustomSky(FogType.WATER, false,
                DimensionType.Skybox.OVERWORLD, true, true));
        assertFalse(SkyRenderPolicy.shouldRenderCustomSky(FogType.WATER, false,
                DimensionType.Skybox.OVERWORLD, false, false));
        assertEquals(0.0f, SkyRenderPolicy.waterSkyAttenuation(FogType.POWDER_SNOW, 24.0f, false));
        assertEquals(0.0f, SkyRenderPolicy.waterSkyAttenuation(FogType.LAVA, 24.0f, false));
    }

    @Test
    void skyShaderAppliesWaterMediumToAllAuthoredModesAndKeepsFogContract() throws Exception {
        String shader = Files.readString(Path.of(
                "src/main/resources/assets/combatant/shaders/world/environment/reimagined_skybox.frag"));
        assertTrue(shader.contains("vec4 u_Medium;"));
        assertTrue(shader.contains("vec3 applySkyMedium(vec3 radiance)"));
        assertTrue(shader.contains("if (fraction <= 0.0) return radiance;"));
        assertTrue(shader.contains("applySkyMedium(ambHole_render"));
        assertTrue(shader.contains("applySkyMedium(max(alternate, vec3(0.0)))"));
        assertTrue(shader.contains("applySkyMedium(max(sky, vec3(0.)))"));
        assertTrue(shader.contains("uniform Fog"), "water fog UBO contract remains declared");
        assertFalse(shader.contains("apply_fog("),
                "custom sky must not delegate to the vanilla FogColor erasure path");
        assertFalse(shader.contains("discard"), "sky must not be discarded underwater");
    }

    private static float[] vanillaSkyPass(float[] sky, float skyFogEnd, float[] fogColor) {
        float coverage = SkyRenderPolicy.vanillaSkyFogCoverage(SkyRenderPolicy.SKY_DISC_RADIUS, skyFogEnd);
        return mix(sky, fogColor, coverage);
    }

    private static float[] customSkyPass(float[] sky, FogType fogType, float skyFogEnd, float[] fogColor) {
        return mix(sky, fogColor, SkyRenderPolicy.waterSkyAttenuation(fogType, skyFogEnd, false));
    }

    private static float[] mix(float[] a, float[] b, float t) {
        float[] out = new float[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[i] + (b[i] - a[i]) * t;
        return out;
    }
}
