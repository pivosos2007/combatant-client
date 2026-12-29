/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.gui.workspace;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class ClickGuiIslandSectionsTest {
    private static final List<ClickGuiIslandSections.Section> SECTIONS = List.of(
            new ClickGuiIslandSections.Section("combatant:modules", "Modules"),
            new ClickGuiIslandSections.Section("combatant:settings", "Settings"));

    @Test
    void centersTabBarAndTracksActiveTargetAndHover() {
        float[] widths = {40f, 38f};
        ClickGuiIslandSections.Geometry geometry = ClickGuiIslandSections.layout(
                SECTIONS, "combatant:settings", widths, 400f, 285f, 20f);
        assertEquals(ClickGuiIslandSections.HEIGHT, geometry.height(), 1e-6f);
        assertEquals(ClickGuiIslandSections.Y, geometry.y(), 1e-6f);
        assertEquals(96f * 2, geometry.width(), 1e-6f);
        assertEquals((400f - 192f) * 0.5f, geometry.x(), 1e-6f);
        assertEquals(1, geometry.activeIndex());
        assertEquals(96f, geometry.activeTargetX(), 1e-6f);
        assertEquals(96f, geometry.activeTargetWidth(), 1e-6f);
        assertEquals(1, geometry.hit(geometry.x() + 120f, 20f));
        assertTrue(geometry.tabs().get(1).active());
        assertTrue(geometry.tabs().get(1).hovered());
        assertFalse(geometry.tabs().get(0).hovered());

        int searchedHit = ClickGuiIslandSections.layout(
                SECTIONS, "combatant:settings", widths, 400f, -1000f, -1000f)
                .hit(geometry.x() + 120f, 20f);
        assertEquals(1, searchedHit);
    }

    @Test
    void minimumWidthAndHitOutsideBarStayStable() {
        assertEquals(96f, ClickGuiIslandSections.tabWidth(0f), 1e-6f);
        assertEquals(96f, ClickGuiIslandSections.tabWidth(Float.NaN), 1e-6f);
        assertEquals(156f, ClickGuiIslandSections.tabWidth(120f), 1e-6f);
        var geometry = ClickGuiIslandSections.layout(
                SECTIONS, "unknown", new float[]{0f, 0f}, 192f, 12f, 20f);
        assertEquals(0, geometry.activeIndex(), "unknown active section falls back to first");
        assertTrue(geometry.tabs().get(0).active(), "fallback section is rendered active");
        assertEquals(-1, geometry.hit(200f, 20f));
        assertEquals(-1, geometry.hit(96f, 80f));
        assertEquals(0f, geometry.x(), 1e-6f);
    }
}
