/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiGlassShaderVisualTest {
    @Test
    void exactBuiltInIdsSelectTheirOwnResourceContracts() {
        assertSame(UiGlassShaderVisual.DEFAULT, UiGlassShaderVisual.resolve(null));
        assertFalse(UiGlassShaderVisual.DEFAULT.custom());
        assertSame(UiGlassShaderVisual.FLOW, resolve("flow"));
        assertSame(UiGlassShaderVisual.IMPACT, resolve("impact"));
        assertSame(UiGlassShaderVisual.RIPPLE, resolve("ripple"));
        assertSame(UiGlassShaderVisual.TOOLTIP, resolve("tooltip"));
        assertSame(UiGlassShaderVisual.ICE_BLEND, resolve("ice_blend"));
        assertSame(UiGlassShaderVisual.CLIMATE, resolve("climate"));
        for (UiGlassShaderVisual visual : UiGlassShaderVisual.values()) {
            assertEquals(visual != UiGlassShaderVisual.DEFAULT, visual.custom());
            assertEquals(visual == UiGlassShaderVisual.ICE_BLEND, visual.needsIce());
            assertEquals(visual == UiGlassShaderVisual.CLIMATE, visual.needsClimate());
        }
    }

    @Test
    void unrelatedShaderWithSameSuffixIsNotAdmitted() {
        assertNull(UiGlassShaderVisual.resolve(Identifier.fromNamespaceAndPath(
                "combatant", "shaders/addon/ui/glass/ui_glass_climate.frag")));
        assertNull(resolve("unknown"));
        assertFalse(UiGlassShaderVisual.CLIMATE.matches(null));
    }

    private static UiGlassShaderVisual resolve(String name) {
        return UiGlassShaderVisual.resolve(Identifier.fromNamespaceAndPath(
                "combatant", "shaders/ui/glass/ui_glass_" + name + ".frag"));
    }
}
