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

final class UiNativeGlassVisualTest {
    @Test
    void exactBuiltInIdsSelectTheirOwnResourceContracts() {
        assertSame(UiNativeGlassVisual.DEFAULT, UiNativeGlassVisual.resolve(null));
        assertFalse(UiNativeGlassVisual.DEFAULT.custom());
        assertSame(UiNativeGlassVisual.FLOW, resolve("flow"));
        assertSame(UiNativeGlassVisual.IMPACT, resolve("impact"));
        assertSame(UiNativeGlassVisual.RIPPLE, resolve("ripple"));
        assertSame(UiNativeGlassVisual.TOOLTIP, resolve("tooltip"));
        assertSame(UiNativeGlassVisual.ICE_BLEND, resolve("ice_blend"));
        assertSame(UiNativeGlassVisual.CLIMATE, resolve("climate"));
        for (UiNativeGlassVisual visual : UiNativeGlassVisual.values()) {
            assertEquals(visual != UiNativeGlassVisual.DEFAULT, visual.custom());
            assertEquals(visual == UiNativeGlassVisual.ICE_BLEND, visual.needsIce());
            assertEquals(visual == UiNativeGlassVisual.CLIMATE, visual.needsClimate());
        }
    }

    @Test
    void unrelatedShaderWithSameSuffixIsNotAdmitted() {
        assertNull(UiNativeGlassVisual.resolve(Identifier.fromNamespaceAndPath(
                "combatant", "shaders/addon/ui/glass/ui_glass_climate.frag")));
        assertNull(resolve("unknown"));
        assertFalse(UiNativeGlassVisual.CLIMATE.matches(null));
    }

    private static UiNativeGlassVisual resolve(String name) {
        return UiNativeGlassVisual.resolve(Identifier.fromNamespaceAndPath(
                "combatant", "shaders/ui/glass/ui_glass_" + name + ".frag"));
    }
}
