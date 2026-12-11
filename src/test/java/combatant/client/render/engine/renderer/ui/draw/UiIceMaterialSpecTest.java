/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.draw;

import combatant.client.render.engine.ui.material.UiIceMaterialSpec;
import combatant.client.render.engine.ui.material.UiLiquidGlassMaterial;
import combatant.client.render.engine.ui.material.UiMaterialCatalog;
import combatant.client.render.engine.ui.material.UiMaterialLightingSpec;
import combatant.client.render.engine.ui.material.UiHoneycombMaterialSpec;
import combatant.client.render.engine.ui.material.UiMaterialSpec;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiIceMaterialSpecTest {
    @Test
    void oneAppearanceCanBeUsedForSolidAndGlass() {
        UiIceMaterialSpec ice = UiIceMaterialSpec.LIGHT.withSeed(12f).withFreezing(0.6f, 0.3f);
        UiSurfaceMaterialSpec surface = ice.asSurface();

        assertEquals(UiSurfaceMaterialSpec.Mode.ICE, surface.mode());
        assertEquals(ice, surface.ice());
        assertEquals(UiMaterialSpec.Family.SOLID, surface.family());
        assertFalse(surface.samplesBackdrop());
        UiLiquidGlassMaterial glass = UiLiquidGlassMaterial.DEFAULT.withIce(ice);
        assertEquals(UiMaterialSpec.Family.GLASS, glass.family());
        assertEquals("shaders/ui/glass/ui_glass_ice_blend.frag", glass.visual().shader().getPath());
        assertTrue(glass.visual().usesIceTextures());
        assertNotNull(getClass().getResource("/assets/combatant/" + glass.visual().shader().getPath()));
        assertEquals(ice.seed(), glass.visual().parameters().get(0).floatValue());
        assertEquals(ice.density(), glass.visual().parameters().get(1).floatValue());
        assertEquals(ice.displacementPx(), glass.visual().sampleReachPx());
    }

    @Test
    void materialCapabilitiesMatchPipelineFamilies() {
        UiMaterialSpec.Content content = UiSurfaceMaterialSpec.GRAPHITE.withLighting(UiMaterialLightingSpec.CURRENT);
        assertTrue(content.samplesBackdrop());
        assertTrue(UiSurfaceMaterialSpec.GRAPHITE.withMicrotexture(true).usesMaterialTexture());
        assertFalse(UiSurfaceMaterialSpec.GRAPHITE.usesMaterialTexture());
        assertFalse(UiSurfaceMaterialSpec.PHOSPHOR_LED.withLighting(UiMaterialLightingSpec.CURRENT).samplesBackdrop());
        assertFalse(UiSurfaceMaterialSpec.PHOSPHOR_LED.withMicrotexture(true).usesMaterialTexture());
        assertFalse(UiHoneycombMaterialSpec.HEX_PATH.samplesBackdrop());
        assertTrue(UiLiquidGlassMaterial.DEFAULT.samplesBackdrop());
    }

    @Test
    void glassCatalogReusesImmutableOpticalPresets() {
        assertSame(UiMaterialCatalog.glass("reactive-smoked"), UiMaterialCatalog.glass("smoked_glass"));
        assertSame(UiMaterialCatalog.glass("soft-lens"), UiMaterialCatalog.glass("soft_lens"));
        assertSame(UiMaterialCatalog.glass("etched-glass"), UiMaterialCatalog.glass("etched_glass"));
    }

    @Test
    void invalidParameterValuesAreClampedAndNonFiniteValuesSanitized() {
        UiIceMaterialSpec ice = new UiIceMaterialSpec(
                Float.NaN, -1f, Float.POSITIVE_INFINITY, -0.4f,
                4f, 200f, -8f, 1f);
        assertEquals(0f, ice.seed());
        assertEquals(0.5f, ice.density());
        assertEquals(0f, ice.frost());
        assertEquals(0f, ice.cracks());
        assertEquals(1f, ice.blueAbsorption());
        assertEquals(12f, ice.displacementPx());
        assertEquals(0f, ice.facetContrast());
        assertEquals(0.25f, ice.clarity());
    }

    @Test
    void independentSeedsDoNotMutateSharedPreset() {
        UiIceMaterialSpec a = UiIceMaterialSpec.LIGHT.withSeed(1f);
        UiIceMaterialSpec b = UiIceMaterialSpec.LIGHT.withSeed(2f);
        assertNotEquals(a, b);
        assertEquals(0f, UiIceMaterialSpec.LIGHT.seed());
    }
}
