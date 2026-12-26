/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.visibility;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

final class SharedHiZTest {
    @Test
    void entryPointsAreSafeWithoutAnActiveBackend() {
        SharedHiZ hiZ = SharedHiZ.get();
        assertNull(hiZ.prepare(null, null, 64, 64, 1L, null));
        assertNull(hiZ.prepare(null, null, 0, 64, 1L, null));
        assertNull(hiZ.prepare(null, null, 64, 64, Long.MIN_VALUE, null));
        assertDoesNotThrow(() -> hiZ.prewarm(null));
        assertDoesNotThrow(() -> hiZ.releaseBackendResources(null));
        assertDoesNotThrow(hiZ::invalidate);
    }

    @Test
    void computeShaderResourcesArePackaged() {
        ClassLoader loader = SharedHiZ.class.getClassLoader();
        assertNotNull(loader.getResource("assets/combatant/shaders/visibility/hiz_base.comp"));
        assertNotNull(loader.getResource("assets/combatant/shaders/visibility/hiz_reduce.comp"));
    }
}
