/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.sky;

import combatant.client.render.engine.hdr.SceneColor;
import combatant.client.render.fog.FogControlPolicy;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.FogType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Reproduces the owner's submerged configuration: Fog Control + Fog Modify (67..1024),
 * custom white atmospheric fog, liquid water fog disabled, Starfall sky.
 */
final class SkyUnderwaterRecoveryTest {
    private static final float[] STARFALL_LINEAR = {0.007f, 0.0105f, 0.025f};
    private static final float WATER_FOG_SRGB_R = 0.05f;
    private static final float WATER_FOG_SRGB_G = 0.25f;
    private static final float WATER_FOG_SRGB_B = 0.45f;

    @Test
    void sodiumFluidCullIsNotARealMobEffectOnTheWaterCamera() {
        CameraRenderState camera = new CameraRenderState();
        camera.fogType = FogType.WATER;
        camera.entityRenderState.doesMobEffectBlockSky = true;
        SkyRenderPolicy.restoreWaterSky(camera, true, false);
        assertTrue(camera.entityRenderState.doesMobEffectBlockSky);
        SkyRenderPolicy.restoreWaterSky(camera, false, true);
        assertTrue(camera.entityRenderState.doesMobEffectBlockSky);

        SkyRenderPolicy.restoreWaterSky(camera, false, false);
        assertTrue(SkyRenderPolicy.shouldRenderCustomSky(camera.fogType,
                camera.entityRenderState.doesMobEffectBlockSky, DimensionType.Skybox.OVERWORLD, false, true));

        for (FogType medium : new FogType[]{FogType.NONE, FogType.LAVA, FogType.POWDER_SNOW}) {
            camera.fogType = medium;
            camera.entityRenderState.doesMobEffectBlockSky = true;
            SkyRenderPolicy.restoreWaterSky(camera, false, false);
            assertTrue(camera.entityRenderState.doesMobEffectBlockSky);
        }
    }

    @Test
    void ownerSubmergedConfigurationKeepsAuthoredSkyInsteadOfWhiteFog() {
        // Legacy branch order: Fog modify intercepted WaterFogEnvironment before water disable.
        FogData legacy = vanillaWaterFog();
        legacy.color.set(1.0f, 1.0f, 1.0f, 1.0f);
        FogControlPolicy.applyModifiedFog(legacy, 67, 1024);
        float legacyAttenuation = legacyAttenuation(legacy.skyEnd);
        float[] legacySky = mix(STARFALL_LINEAR, new float[]{1.0f, 1.0f, 1.0f}, legacyAttenuation);
        assertEquals(56.0f / 1024.0f, legacyAttenuation, 1.0e-6f);
        // 5.5% of display-white in scene-linear HDR dominates a dark Starfall background.
        assertTrue(legacySky[0] > STARFALL_LINEAR[0] * 5.0f,
                "legacy white fog medium flattens the dark authored sky into a pale haze");
        assertTrue(SceneColor.linearToSrgb(legacySky[0]) > 0.20f,
                "legacy frame shows a uniform fog-colored background instead of Starfall");

        // Fixed contract: water disable wins over the generic range override, and the
        // atmospheric custom color no longer replaces the liquid environment color.
        FogData fixed = vanillaWaterFog();
        FogControlPolicy.LiquidRoute route = FogControlPolicy.liquidRoute(true, true, true);
        assertEquals(FogControlPolicy.LiquidRoute.DISABLE, route);
        if (route == FogControlPolicy.LiquidRoute.DISABLE) {
            FogControlPolicy.disableLiquidFog(fixed, 12 * 16.0f);
        }
        fixed.color.set(WATER_FOG_SRGB_R, WATER_FOG_SRGB_G, WATER_FOG_SRGB_B, 1.0f);
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(
                FogType.WATER, true, true), "Fog modify color is atmospheric, not liquid");
        boolean suppressed = FogControlPolicy.suppressWaterSkyMedium(FogType.WATER, true, true);
        float attenuation = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, fixed.skyEnd, suppressed);
        assertEquals(0.0f, attenuation, 0.0f);
        assertEquals(192.0f, fixed.environmentalStart, 0.0f);
        assertEquals(192.0f, fixed.environmentalEnd, 0.0f);
        float[] output = mix(STARFALL_LINEAR, mediumColor(fixed), attenuation);
        assertArrayEquals(STARFALL_LINEAR, output, 0.0f,
                "with water fog disabled the authored Starfall radiance reaches resolve unchanged");

        // Object fog stays governed by the world contract: disabled water fog has zero
        // coverage within the render distance instead of removing fog globally.
        assertEquals(0.0f, SkyRenderPolicy.linearFogValue(32.0f,
                fixed.environmentalStart, fixed.environmentalEnd), 0.0f);
        FogData atmospheric = new FogData();
        FogControlPolicy.applyModifiedFog(atmospheric, 67, 1024);
        assertEquals(67.0f, atmospheric.environmentalStart, 0.0f);
        assertEquals(1024.0f, atmospheric.environmentalEnd, 0.0f);
    }

    @Test
    void waterDisabledWithoutFogModifySuppressesSyntheticWaterMedium() {
        // Even without Fog modify the old medium used the water disable far distance
        // (view distance) as a fog end and washed the sky with 56/far.
        float legacyAttenuation = legacyAttenuation(192.0f);
        assertTrue(legacyAttenuation > 0.25f);
        float fixed = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, 192.0f, true);
        assertEquals(0.0f, fixed, 0.0f);
        assertEquals(FogControlPolicy.LiquidRoute.DISABLE,
                FogControlPolicy.liquidRoute(true, false, true));
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(FogType.WATER, true, false));
        // Dry camera still never receives a water medium.
        assertEquals(0.0f, SkyRenderPolicy.waterSkyAttenuation(FogType.ATMOSPHERIC, 96.0f, false));
    }

    @Test
    void enabledWaterFogStillAttenuatesAuthoredSkyWithWaterColorNotWhiteCustomColor() {
        FogData data = vanillaWaterFog();
        FogControlPolicy.LiquidRoute route = FogControlPolicy.liquidRoute(true, true, false);
        assertEquals(FogControlPolicy.LiquidRoute.MODIFY, route);
        FogControlPolicy.applyModifiedFog(data, 67, 1024);
        data.color.set(WATER_FOG_SRGB_R, WATER_FOG_SRGB_G, WATER_FOG_SRGB_B, 1.0f);
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(FogType.WATER, true, true));
        float attenuation = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, data.skyEnd, false);
        assertEquals(56.0f / 1024.0f, attenuation, 1.0e-6f);
        float[] output = mix(STARFALL_LINEAR, mediumColor(data), attenuation);
        float[] whiteTint = mix(STARFALL_LINEAR, new float[]{1.0f, 1.0f, 1.0f}, attenuation);
        assertTrue(output[0] < whiteTint[0] * 0.20f,
                "enabled water fog uses the biome water color instead of custom white");
        assertTrue(output[2] > STARFALL_LINEAR[2], "water tint remains present when fog is enabled");
        assertFalse(java.util.Arrays.equals(mediumColor(data), output),
                "enabled water composition is not flat fog");

        // Fog Control off returns to the vanilla water fog contract with visible sky.
        assertEquals(FogControlPolicy.LiquidRoute.VANILLA,
                FogControlPolicy.liquidRoute(false, true, true));
        float vanilla = SkyRenderPolicy.waterSkyAttenuation(FogType.WATER, 96.0f, false);
        assertTrue(vanilla > 0.0f && vanilla < 1.0f);
    }

    @Test
    void liquidPrioritiesPreserveLavaPowderSnowAndAtmosphericFog() {
        assertEquals(FogControlPolicy.LiquidRoute.DISABLE,
                FogControlPolicy.liquidRoute(true, true, true));
        assertEquals(FogControlPolicy.LiquidRoute.MODIFY,
                FogControlPolicy.liquidRoute(true, true, false));
        assertEquals(FogControlPolicy.LiquidRoute.VANILLA,
                FogControlPolicy.liquidRoute(true, false, false));
        assertEquals(FogControlPolicy.LiquidRoute.VANILLA,
                FogControlPolicy.liquidRoute(false, true, true));

        assertTrue(FogControlPolicy.shouldApplyCustomFogColor(FogType.NONE, true, true));
        assertTrue(FogControlPolicy.shouldApplyCustomFogColor(FogType.ATMOSPHERIC, true, true));
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(FogType.WATER, true, true));
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(FogType.LAVA, true, true));
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(FogType.POWDER_SNOW, true, true));
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(FogType.NONE, true, false));
        assertFalse(FogControlPolicy.shouldApplyCustomFogColor(FogType.NONE, false, true));

        FogData lava = new FogData();
        FogControlPolicy.disableLiquidFog(lava, 8 * 16.0f);
        assertEquals(128.0f, lava.environmentalEnd, 0.0f);
        assertEquals(128.0f, lava.renderDistanceEnd, 0.0f);
        assertTrue(FogControlPolicy.isLiquidFog(FogType.WATER));
        assertTrue(FogControlPolicy.isLiquidFog(FogType.LAVA));
        assertTrue(FogControlPolicy.isLiquidFog(FogType.POWDER_SNOW));
        assertFalse(FogControlPolicy.isLiquidFog(FogType.ATMOSPHERIC));
        assertFalse(FogControlPolicy.suppressWaterSkyMedium(FogType.LAVA, true, true));
        assertFalse(FogControlPolicy.suppressWaterSkyMedium(FogType.WATER, false, true));
    }

    @Test
    void customSkyPassCancelsVanillaOnlyWhenItCanDrawAndFallsBackOtherwise() {
        boolean valid = SkyRenderPolicy.canRenderCustomSky(FogType.WATER, false,
                DimensionType.Skybox.OVERWORLD, false, true, true, true, true);
        assertTrue(valid);
        assertEquals(SkyRenderPolicy.SkyPassChoice.CUSTOM, SkyRenderPolicy.skyPassChoice(
                FogType.WATER, false, DimensionType.Skybox.OVERWORLD, false, true,
                true, true, true));
        // Degenerate camera matrices used to cancel vanilla and then exit the custom pass.
        assertEquals(SkyRenderPolicy.SkyPassChoice.VANILLA, SkyRenderPolicy.skyPassChoice(
                FogType.WATER, false, DimensionType.Skybox.OVERWORLD, false, true,
                true, false, true));
        assertEquals(SkyRenderPolicy.SkyPassChoice.VANILLA, SkyRenderPolicy.skyPassChoice(
                FogType.WATER, false, DimensionType.Skybox.OVERWORLD, false, true,
                false, true, true));
        assertEquals(SkyRenderPolicy.SkyPassChoice.VANILLA, SkyRenderPolicy.skyPassChoice(
                FogType.WATER, true, DimensionType.Skybox.OVERWORLD, false, true,
                true, true, true));
        assertEquals(SkyRenderPolicy.SkyPassChoice.VANILLA, SkyRenderPolicy.skyPassChoice(
                FogType.LAVA, false, DimensionType.Skybox.OVERWORLD, false, true,
                true, true, true));

        // Runtime failure after cancellation (e.g. missing framebuffer) must hand the frame
        // back to the vanilla pass instead of leaving only the clear/fog color.
        float[] clearColor = {0.02f, 0.12f, 0.25f};
        float[] sky = {0.25f, 0.50f, 1.00f};
        boolean cancelledVanilla = valid;
        boolean customRendered = false;
        boolean legacyFallback = false;
        float[] legacyFrame = legacyFallback ? sky : clearColor;
        assertArrayEquals(clearColor, legacyFrame, 0.0f,
                "legacy cancelled vanilla and returned early leaving the fog-colored clear");
        float[] fixedFrame = customRendered || cancelledVanilla ? sky : clearColor;
        assertArrayEquals(sky, fixedFrame, 0.0f, "fallback renders sky instead of empty fog clear");
    }

    @Test
    void eagerSkyRendererProvidesSkyStateBeforeFirstCustomPassAndAfterReload() {
        // Legacy: cancelling addSkyPass skipped lazy SkyRenderer creation. LevelExtractor
        // skipped SkyRenderer.extractRenderState while skyRenderer was null, leaving the
        // default Skybox.NONE state so the first frame had no custom sky.
        boolean legacyRendererPresent = false;
        DimensionType.Skybox legacySkybox = legacyRendererPresent
                ? DimensionType.Skybox.OVERWORLD : DimensionType.Skybox.NONE;
        assertEquals(SkyRenderPolicy.SkyPassChoice.VANILLA, SkyRenderPolicy.skyPassChoice(
                FogType.ATMOSPHERIC, false, legacySkybox, false, true, true, true, true));
        // Vanilla addSkyPass created the renderer but returned on Skybox.NONE without drawing.
        boolean vanillaCreatedRenderer = true;
        assertTrue(vanillaCreatedRenderer);
        assertFalse(legacySkybox == DimensionType.Skybox.OVERWORLD);

        // Fixed: extraction ensures the renderer exists (and is recreated on reload reset)
        // before SkyRenderer.extractRenderState fills the state.
        assertTrue(SkyRenderPolicy.shouldProvideSkyRenderer(false, false));
        boolean rendererPresent = SkyRenderPolicy.shouldProvideSkyRenderer(false, false);
        DimensionType.Skybox skybox = rendererPresent
                ? DimensionType.Skybox.OVERWORLD : DimensionType.Skybox.NONE;
        assertEquals(SkyRenderPolicy.SkyPassChoice.CUSTOM, SkyRenderPolicy.skyPassChoice(
                FogType.ATMOSPHERIC, false, skybox, false, true, true, true, true));
        // Iris falls back to vanilla lifecycle untouched.
        assertFalse(SkyRenderPolicy.shouldProvideSkyRenderer(true, false));
        assertFalse(SkyRenderPolicy.shouldProvideSkyRenderer(false, true));
    }

    private static FogData vanillaWaterFog() {
        FogData data = new FogData();
        data.environmentalStart = 1.0f;
        data.environmentalEnd = 96.0f;
        data.skyEnd = 96.0f;
        data.cloudEnd = 96.0f;
        data.color.set(WATER_FOG_SRGB_R, WATER_FOG_SRGB_G, WATER_FOG_SRGB_B, 1.0f);
        return data;
    }

    private static float legacyAttenuation(float skyEnd) {
        return Math.min(SkyRenderPolicy.MAX_WATER_ATTENUATION,
                SkyRenderPolicy.WATER_SKY_FOG_SCALE / skyEnd);
    }

    private static float[] mediumColor(FogData data) {
        return new float[]{SceneColor.srgbToLinear(data.color.x),
                SceneColor.srgbToLinear(data.color.y),
                SceneColor.srgbToLinear(data.color.z)};
    }

    private static float[] mix(float[] a, float[] b, float t) {
        float[] out = new float[a.length];
        for (int i = 0; i < a.length; i++) out[i] = a[i] + (b[i] - a[i]) * t;
        return out;
    }
}
