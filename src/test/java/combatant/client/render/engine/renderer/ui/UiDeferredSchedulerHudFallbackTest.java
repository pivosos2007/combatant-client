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
    void fallbackIsReadyAgainOnTheNextFrame() {
        UiDeferredScheduler.beginExtractFrame();
        assertTrue(UiDeferredScheduler.needsHudFallback(true));

        UiDeferredScheduler.markHudExtracted();
        assertFalse(UiDeferredScheduler.needsHudFallback(true));

        UiDeferredScheduler.endExtractFrame();
        assertFalse(UiDeferredScheduler.needsHudFallback(true));

        UiDeferredScheduler.beginExtractFrame();
        assertTrue(UiDeferredScheduler.needsHudFallback(true));
    }

    @Test
    void fallbackRequiresThatVanillaIntendedToExtractTheHud() {
        UiDeferredScheduler.beginExtractFrame();
        assertFalse(UiDeferredScheduler.needsHudFallback(false));

        UiDeferredScheduler.endExtractFrame();
        assertFalse(UiDeferredScheduler.needsHudFallback(false));
        assertTrue(UiDeferredScheduler.needsHudFallback(true));
    }
}
