/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WingsGeometryTest {
    private static List<WingsGeometry.Point> vertices(double yaw, double ticks, double strength) {
        var points = new ArrayList<WingsGeometry.Point>();
        WingsGeometry.emit(WingsGeometry.Pose.at(yaw, ticks, 1, strength, 1.5),
                (a, b, c, d, e) -> points.addAll(List.of(a, b, c, d, e)));
        return points;
    }

    @Test
    void bothWingsStayMirroredAndBehindTheBody() {
        for (int tick = 0; tick < 200; tick++) {
            var points = vertices(0, tick, 1.75);
            var turned = vertices(Math.PI / 2, tick, 1.75);
            assertEquals(120, points.size());
            for (int i = 0; i < 60; i++) {
                var left = points.get(i);
                var right = points.get(i + 60);
                assertEquals(-left.x(), right.x());
                assertEquals(left.y(), right.y());
                assertEquals(left.z(), right.z());
                assertTrue(left.z() < 0 && left.x() < 0);
                assertEquals(-left.z(), turned.get(i).x(), 1e-9);
                assertEquals(left.x(), turned.get(i).z(), 1e-9);
            }
        }
    }

    @Test
    void strengthControlsMotionWithoutMovingTheShoulder() {
        assertEquals(vertices(0, 0, 0), vertices(0, 9, 0));
        var start = vertices(0, 0, 1);
        var raised = vertices(0, 9, 1);
        assertEquals(start.getFirst(), raised.getFirst());
        assertNotEquals(start.get(2), raised.get(2));
    }
}
