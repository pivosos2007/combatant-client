/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.core;

import org.joml.Matrix4f;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

final class RenderFrameContextTest {
    @AfterEach
    void resetMatrices() {
        CombatantWorldMatrices.reset();
    }

    @Test
    void identicalPhaseAndMatricesReuseContext() {
        var snapshot = capture();
        var base = context(RenderPhase.NONE, snapshot);
        assertSame(base, base.withPhaseAndWorldMatrices(RenderPhase.NONE, snapshot));
        assertSame(base, base.withPhaseAndWorldMatrices(null, snapshot));
    }

    @Test
    void changingPhaseMatrixOrBothProducesOneUpdatedContext() {
        var first = capture();
        var second = capture();
        var base = context(RenderPhase.NONE, first);

        var byPhase = base.withPhaseAndWorldMatrices(RenderPhase.WORLD_POST_HAND, first);
        assertNotSame(base, byPhase);
        assertEquals(RenderPhase.WORLD_POST_HAND, byPhase.phase());
        assertSame(first, byPhase.worldMatrices());
        assertEquals(base.frameId(), byPhase.frameId());
        assertEquals(base.tickProgress(), byPhase.tickProgress());
        assertNull(byPhase.camera());

        var byMatrices = base.withPhaseAndWorldMatrices(RenderPhase.NONE, second);
        assertNotSame(base, byMatrices);
        assertNotSame(base, byPhase);
        assertSame(second, byMatrices.worldMatrices());

        var byBoth = base.withPhaseAndWorldMatrices(RenderPhase.WORLD_POST_PRE_HAND, second);
        assertNotSame(base, byBoth);
        assertEquals(RenderPhase.WORLD_POST_PRE_HAND, byBoth.phase());
        assertSame(second, byBoth.worldMatrices());
    }

    private static CombatantWorldMatrices.Snapshot capture() {
        CombatantWorldMatrices.capture(new Matrix4f(), new Matrix4f(), new Matrix4f());
        return CombatantWorldMatrices.snapshot();
    }

    private static RenderFrameContext context(RenderPhase phase, CombatantWorldMatrices.Snapshot matrices) {
        return new RenderFrameContext(7L, 0.5f, 1.0f, 2.0f,
                phase, null, null, null, null, null, null, null, null, matrices);
    }
}
