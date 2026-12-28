/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MainMenuShowroomLayoutTest {
    @Test
    void navigationKeepsDistinctHitTargetsAndFitsAboveTheWarningAtDifferentAspectRatios() {
        for (float[] size : new float[][]{{800, 1080}, {1024, 840}, {1920, 1080}, {2560, 1080}}) {
            var layout = MainMenuShowroomLayout.of(size[0], size[1], 7);
            float x = layout.navX() + layout.navWidth() / 2;
            assertTrue(layout.navX() > 0 && layout.navX() + layout.navWidth() < size[0]);
            assertTrue(layout.headerY() < layout.navY());
            assertTrue(layout.warningY() > layout.rowY(6) + layout.rowHeight());
            assertTrue(layout.warningY() < size[1] * .89f);
            assertFalse(layout.containsHero(x, layout.navY()));
            for (int row = 0; row < 7; row++) {
                float top = layout.rowY(row);
                float bottom = top + layout.rowHeight();
                var geometry = MainMenuNavigationGeometry.of(layout, row);
                var body = geometry.body().bounds();
                var icon = geometry.iconPlate().bounds();
                assertEquals(top, body.y(), .001f);
                assertEquals(bottom, body.y() + body.height(), .001f);
                assertTrue(icon.x() > body.x() && icon.y() > body.y());
                assertTrue(icon.y() + icon.height() < body.y() + body.height());
                assertEquals(row, layout.hoveredRow(x, top, 7));
                assertEquals(row, layout.hoveredRow(x, (top + bottom) / 2, 7));
                assertEquals(-1, layout.hoveredRow(x, bottom, 7));
                assertEquals(-1, layout.hoveredRow(layout.navX() - 1, top, 7));
            }
        }
    }

    @Test
    void playAndQuitGroupsHaveMoreSpaceThanAdjacentRows() {
        var layout = MainMenuShowroomLayout.of(1920, 1080, 7);
        assertTrue(layout.rowY(2) - layout.rowY(1) > layout.rowY(1) - layout.rowY(0));
        assertTrue(layout.rowY(6) - layout.rowY(5) > layout.rowY(5) - layout.rowY(4));
    }
}
