/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.prewarm;

import combatant.client.render.engine.text.FontInfo;
import combatant.client.render.engine.ui.material.UiSurfaceMaterialSpec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

final class RenderPrewarmPlanTest {

    @Test
    void executesAllCollectedPhasesInOneBatchWithoutSkippingItems() {
        RenderPrewarmManager.WarmupPlan plan = new RenderPrewarmManager.WarmupPlan();
        Identifier svg1 = Identifier.fromNamespaceAndPath("combatant", "icons/a.svg");
        Identifier svg2 = Identifier.fromNamespaceAndPath("combatant", "icons/b.svg");
        Identifier svg3 = Identifier.fromNamespaceAndPath("combatant", "icons/c.svg");
        Identifier glass1 = Identifier.fromNamespaceAndPath("combatant", "shaders/glass1.fsh");
        Identifier glass2 = Identifier.fromNamespaceAndPath("combatant", "shaders/glass2.fsh");

        plan.enqueueFull(
                true,
                List.of(new FontInfo("Inter", 400)),
                List.of(),
                true,
                List.of(svg1, svg2, svg3),
                List.of(glass1, glass2),
                List.of(UiSurfaceMaterialSpec.Mode.GRAPHITE, UiSurfaceMaterialSpec.Mode.ICE)
        );

        List<String> steps = new ArrayList<>();
        RenderPrewarmManager.SliceExecutor recorder = new RenderPrewarmManager.SliceExecutor() {
            @Override
            public void prewarmCpu() {
                steps.add("cpu");
            }

            @Override
            public void prewarmFonts(Set<FontInfo> fonts, Set<Enum<?>> fontAssets) {
                steps.add("fonts:" + fonts.size() + ":" + fontAssets.size());
            }

            @Override
            public void prewarmUiObjects() {
                steps.add("ui");
            }

            @Override
            public void prewarmSvg(Identifier id) {
                steps.add("svg:" + id.getPath());
            }

            @Override
            public void prewarmGlassShader(Identifier shader) {
                steps.add("glass:" + shader.getPath());
            }

            @Override
            public void prewarmPbrMaterial(UiSurfaceMaterialSpec.Mode mode) {
                steps.add("pbr:" + mode.name());
            }
        };

        plan.executeAll(recorder);
        assertFalse(plan.hasWork());
        assertFalse(plan.hasWork());

        assertEquals(List.of(
                "cpu",
                "fonts:1:0",
                "ui",
                "svg:icons/a.svg",
                "svg:icons/b.svg",
                "svg:icons/c.svg",
                "glass:shaders/glass1.fsh",
                "glass:shaders/glass2.fsh",
                "pbr:GRAPHITE",
                "pbr:ICE"
        ), steps);
    }

    @Test
    void materialOnlyBatchCoalescesDuplicatesAndClearEmptiesQueuedWork() {
        RenderPrewarmManager.WarmupPlan plan = new RenderPrewarmManager.WarmupPlan();
        Identifier glass = Identifier.fromNamespaceAndPath("combatant", "shaders/glass.fsh");
        plan.enqueueMaterials(
                List.of(glass, glass),
                List.of(UiSurfaceMaterialSpec.Mode.ICE, UiSurfaceMaterialSpec.Mode.ICE));
        assertTrue(plan.hasWork());

        List<String> steps = new ArrayList<>();
        plan.executeMaterials(new RenderPrewarmManager.SliceExecutor() {
            @Override public void prewarmCpu() { }
            @Override public void prewarmFonts(Set<FontInfo> fonts, Set<Enum<?>> fontAssets) { }
            @Override public void prewarmUiObjects() { }
            @Override public void prewarmSvg(Identifier id) { }
            @Override public void prewarmGlassShader(Identifier shader) { steps.add("glass:" + shader.getPath()); }
            @Override public void prewarmPbrMaterial(UiSurfaceMaterialSpec.Mode mode) { steps.add("pbr:" + mode.name()); }
        });
        assertFalse(plan.hasWork());
        assertEquals(List.of("glass:shaders/glass.fsh", "pbr:ICE"), steps);

        plan.enqueueMaterials(List.of(glass), List.of(UiSurfaceMaterialSpec.Mode.ICE));
        assertTrue(plan.hasWork());
        plan.clear();
        assertFalse(plan.hasWork());
    }
}
