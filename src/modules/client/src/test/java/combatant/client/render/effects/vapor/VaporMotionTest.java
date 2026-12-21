/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.effects.vapor;

import org.junit.jupiter.api.Test;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

final class VaporMotionTest {
    private static List<Double> path(int steps) {
        var emitter = new VaporMotion.Emitter();
        List<Double> events = new ArrayList<>();
        for (int i = 0; i < steps; i++) {
            emitter.advance(12.0 / steps, 2000.0 * i / steps, 2000.0 * (i + 1) / steps,
                    0.3, 1000.0 / 14, (fraction, time) -> events.add(time));
        }
        return events;
    }

    @Test void emissionDoesNotDependOnPathSubdivision() {
        List<Double> a = path(40), b = path(288);
        assertFalse(a.isEmpty());
        assertEquals(a.size(), b.size());
        for (int i = 0; i < a.size(); i++) assertEquals(a.get(i), b.get(i), 1e-7);
        for (int i = 1; i < a.size(); i++) assertTrue(a.get(i) - a.get(i - 1) >= 1000.0 / 14 - 1e-7);
    }

    @Test void stationaryAndResetDoNotEmit() {
        var emitter = new VaporMotion.Emitter();
        emitter.advance(0.2, 0, 50, 0.3, 50, (f,t) -> fail("premature emission"));
        emitter.advance(0, 50, 100, 0.3, 50, (f,t) -> fail("stationary emission"));
        emitter.reset();
        emitter.advance(0.2, 100, 150, 0.3, 50, (f,t) -> fail("reset retained distance"));
    }

    @Test void burstAndRiseAreContinuousAndExpire() {
        var before = VaporMotion.shape(319.999f, 320, 1600, .3f, 1.6f);
        var after = VaporMotion.shape(320, 320, 1600, .3f, 1.6f);
        assertEquals(before.horizontal(), after.horizontal(), 1e-5f);
        assertEquals(before.vertical(), after.vertical(), 1e-5f);
        assertEquals(before.lift(), after.lift(), 1e-5f);
        assertEquals(before.envelope(), after.envelope(), 1e-5f);
        assertEquals(0f, VaporMotion.shape(-1, 320, 1600, .3f, 1.6f).envelope());
        assertEquals(0f, VaporMotion.shape(1920, 320, 1600, .3f, 1.6f).envelope());
        for (int age = 0; age < 1920; age++) {
            var shape = VaporMotion.shape(age, 320, 1600, .3f, 1.6f);
            assertTrue(shape.envelope() >= 0 && shape.envelope() <= 1);
            assertTrue(shape.horizontal() >= 0 && shape.vertical() >= 0 && shape.lift() >= 0);
        }
    }
}
