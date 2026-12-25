/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.light;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class LightmapUpdateGateTest {
    private static final Object LEVEL = new Object();
    private static final Object PLAYER = new Object();
    private static final Object DIMENSION = new Object();

    @Test
    void firstSampleAndIdenticalSamplesAreHandledOnce() {
        var gate = new LightmapUpdateGate();
        var sample = sample(false);
        assertTrue(gate.shouldUpdate(sample));
        assertFalse(gate.shouldUpdate(sample));
        assertFalse(gate.shouldUpdate(sample(false)));
    }

    @Test
    void everyLightmapInputComponentInvalidatesTheCachedSample() throws Exception {
        var base = sample(false);
        RecordComponent[] components = LightmapUpdateGate.Sample.class.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        for (int i = 0; i < components.length; i++) types[i] = components[i].getType();
        Constructor<LightmapUpdateGate.Sample> constructor = LightmapUpdateGate.Sample.class.getDeclaredConstructor(types);
        for (int changed = 0; changed < components.length; changed++) {
            if (components[changed].getName().equals("forcedRefresh")) continue;
            Object[] values = new Object[components.length];
            for (int i = 0; i < components.length; i++) values[i] = components[i].getAccessor().invoke(base);
            Object value = values[changed];
            if (value instanceof Float number) values[changed] = number + 0.1f;
            else if (value instanceof Boolean flag) values[changed] = !flag;
            else values[changed] = new Object();
            var gate = new LightmapUpdateGate();
            assertTrue(gate.shouldUpdate(base));
            var mutated = constructor.newInstance(values);
            assertTrue(gate.shouldUpdate(mutated), components[changed].getName());
            assertFalse(gate.shouldUpdate(mutated));
        }
    }

    @Test
    void forcedRefreshAlwaysRunsAndClearsOnTransition() {
        var gate = new LightmapUpdateGate();
        assertTrue(gate.shouldUpdate(sample(false)));
        var forced = sample(true);
        assertTrue(gate.shouldUpdate(forced));
        assertTrue(gate.shouldUpdate(forced));
        assertTrue(gate.shouldUpdate(sample(false)));
        assertFalse(gate.shouldUpdate(sample(false)));
    }

    @Test
    void resetForcesTheNextTick() {
        var gate = new LightmapUpdateGate();
        var sample = sample(false);
        assertTrue(gate.shouldUpdate(sample));
        assertFalse(gate.shouldUpdate(sample));
        gate.reset();
        assertTrue(gate.shouldUpdate(sample));
    }

    private static LightmapUpdateGate.Sample sample(boolean forced) {
        return new LightmapUpdateGate.Sample(LEVEL, PLAYER, DIMENSION, forced,
                0.1f, 0.2f, 0.3f, 0.5f,
                0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f,
                1.0f, 1.1f, 1.2f, 0.5f, 0.25f, 3.0f, 2.0f,
                false, false, false);
    }
}
