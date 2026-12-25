/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.helpers.ClipFunction;
import combatant.client.render.helpers.ScissorFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiDeferredSchedulerRecoveryTest {
    @BeforeEach
    @AfterEach
    void reset() {
        UiDeferredScheduler.discardPending();
        ClipFunction.resetForNewFrame();
        ScissorFunction.resetForNewFrame();
        GlobalScissorState.resetForNewFrame();
    }

    @Test
    void nextFrameAfterFailedExtractionClearsActiveScissorAndRemainsUsable() {
        UiDeferredScheduler.beginExtractFrame();
        GlobalScissorState.push(10, 20, 120, 60);
        assertTrue(GlobalScissorState.isSet());
        assertNotNull(GlobalScissorState.snapshot());

        // Simulate extract unwinding before endExtractFrame: lifecycle remains RECORDING.
        UiDeferredScheduler.beginExtractFrame();
        assertFalse(GlobalScissorState.isSet());
        assertNull(GlobalScissorState.snapshot());
        assertNull(GlobalScissorState.logicalSnapshot());
        assertSame(UiScissorSnapshot.NONE, ScissorFunction.currentSnapshot());

        UiDeferredScheduler.endExtractFrame();
        UiDeferredScheduler.drain(UiLayer.AFTER_VANILLA_GUI);
    }
}
