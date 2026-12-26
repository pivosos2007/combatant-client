/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import com.mojang.blaze3d.vertex.PoseStack;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LowFireTest {
    @Test
    void loweringIsRelativeAndCannotLeakIntoOtherOverlays() {
        PoseStack matrices = new PoseStack();
        matrices.translate(3f, 0.5f, 1f);
        var before = matrices.last();
        LowFire.submitLowered(matrices, 0.35f, () -> {
            var pose = matrices.last().pose();
            assertEquals(3f, pose.m30());
            assertEquals(0.15f, pose.m31(), 0.00001f);
            assertEquals(1f, pose.m32());
        });
        assertSame(before, matrices.last());
        assertEquals(0.5f, matrices.last().pose().m31());

        assertThrows(IllegalStateException.class, () ->
                LowFire.submitLowered(matrices, 0.2f, () -> { throw new IllegalStateException(); }));
        assertSame(before, matrices.last());
        assertEquals(0.5f, matrices.last().pose().m31());
    }
}
