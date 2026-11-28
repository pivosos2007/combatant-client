/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.chat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class VisorChatProjectionTest {
    @Test
    void fitsViewportAndRoundTripsEvenNearScreenEdges() {
        for (float yaw : new float[]{-35f, 0f, 35f}) {
            var projection = VisorChatProjection.create(390f, 290f, 560f, 420f,
                    640f, 480f, yaw, 20f, -10f, 1.2f, 1.2f);
            var bounds = projection.projectedBounds();
            assertTrue(bounds.x() >= 5.99f);
            assertTrue(bounds.y() >= 5.99f);
            assertTrue(bounds.x() + bounds.width() <= 634.01f);
            assertTrue(bounds.y() + bounds.height() <= 474.01f);
            for (int i = 0; i <= 8; i++) {
                for (int j = 0; j <= 8; j++) {
                    double x = 390 + 560 * i / 8.0;
                    double y = 290 + 420 * j / 8.0;
                    double[] screen = new double[2], local = new double[2];
                    projection.warp().map(x, y, screen);
                    assertTrue(projection.warp().inverse(screen[0], screen[1], local));
                    assertEquals(x, local[0], 1e-5);
                    assertEquals(y, local[1], 1e-5);
                }
            }
        }
    }

    @Test
    void unwarpedViewportPreservesLogicalOrigin() {
        var projection = VisorChatProjection.create(30f, 50f, 400f, 200f,
                1920f, 1080f, 0f, 0f, 0f, 1f, 1f);
        assertEquals(30f, projection.projectedBounds().x(), 1e-4);
        assertEquals(50f, projection.projectedBounds().y(), 1e-4);
        assertEquals(400f, projection.projectedBounds().width(), 1e-4);
        assertEquals(200f, projection.projectedBounds().height(), 1e-4);
    }
}
