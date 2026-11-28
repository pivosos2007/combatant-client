/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.mainmenu;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MainMenuShowroomSceneTest {
    @Test
    void illuminationHasNoVisibleBoundaryAtMeshLimits() {
        for (int i = 0; i <= 100; i++) {
            float u = -.20f + 1.40f * i / 100f;
            float v = -.23f + 1.51f * i / 100f;
            assertEquals(0, MainMenuShowroomScene.studioColor(u, -.23f) >>> 24);
            assertEquals(0, MainMenuShowroomScene.studioColor(u, 1.28f) >>> 24);
            assertEquals(0, MainMenuShowroomScene.studioColor(-.20f, v) >>> 24);
            assertEquals(0, MainMenuShowroomScene.studioColor(1.20f, v) >>> 24);
        }
    }

    @Test
    void lightFieldFadesOutsideItsSupport() {
        assertEquals(1f, MainMenuShowroomScene.pool(.5f, .5f, .5f, .5f, .5f, .5f));
        assertEquals(0f, MainMenuShowroomScene.pool(1.1f, .5f, .5f, .5f, .5f, .5f));
        float previous = 1f;
        for (int i = 1; i <= 100; i++) {
            float weight = MainMenuShowroomScene.pool(.5f + i * .005f, .5f, .5f, .5f, .5f, .5f);
            assertTrue(weight >= 0 && weight <= previous + 1e-6f);
            previous = weight;
        }
    }

    @Test
    void emissionIsLocalizedToSegmentAndFloor() {
        assertTrue(MainMenuShowroomScene.spillWeight(.73f, .32f) > .70f);
        assertTrue(MainMenuShowroomScene.spillWeight(.69f, .88f) > .30f);
        assertEquals(0f, MainMenuShowroomScene.spillWeight(0f, .5f));
    }
}
