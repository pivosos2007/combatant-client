/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class UiDeferredSchedulerHudFallbackTest {

    @AfterEach
    void tearDown() {
        UiDeferredScheduler.discardPending();
    }

    @Test
    void beginExtractFrameResetsHudExtractionAndMarkHudExtractedSetsIt() {
        UiDeferredScheduler.beginExtractFrame();
        assertFalse(UiDeferredScheduler.hadHudExtractionThisFrame());

        UiDeferredScheduler.markHudExtracted();
        assertTrue(UiDeferredScheduler.hadHudExtractionThisFrame());

        UiDeferredScheduler.endExtractFrame();
        assertTrue(UiDeferredScheduler.hadHudExtractionThisFrame());

        UiDeferredScheduler.beginExtractFrame();
        assertFalse(UiDeferredScheduler.hadHudExtractionThisFrame());
    }

    @Test
    void skippedHudExtractionLeavesFlagFalseAfterEndExtractFrameForFallbackDrain() {
        UiDeferredScheduler.beginExtractFrame();
        assertFalse(UiDeferredScheduler.hadHudExtractionThisFrame());

        UiDeferredScheduler.endExtractFrame();
        assertFalse(UiDeferredScheduler.hadHudExtractionThisFrame());
    }
}
