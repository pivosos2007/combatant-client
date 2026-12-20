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
    @Test
    void waterKeepsCustomSkyEnabledWithAttenuationInsteadOfSkippingOrClearing() {
        assertFalse(SkyRenderPolicy.shouldSkipSky(FogType.WATER, false));
        assertTrue(SkyRenderPolicy.shouldRenderCustomSky(FogType.WATER, false,
                DimensionType.Skybox.OVERWORLD, false, true));
        assertTrue(SkyRenderPolicy.mediumAttenuation(FogType.WATER) > 0f);
        assertTrue(SkyRenderPolicy.mediumAttenuation(FogType.WATER) < 1f,
                "Underwater sky must stay visible, not be replaced by flat fog");
        // Dry camera does not alter authored sky radiance.
        assertEquals(0f, SkyRenderPolicy.mediumAttenuation(FogType.ATMOSPHERIC));
        assertEquals(0f, SkyRenderPolicy.mediumAttenuation(FogType.NONE));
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
        assertEquals(0f, SkyRenderPolicy.mediumAttenuation(FogType.POWDER_SNOW));
        assertEquals(0f, SkyRenderPolicy.mediumAttenuation(FogType.LAVA));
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
        assertFalse(shader.contains("discard"), "sky must not be discarded underwater");
    }
}
