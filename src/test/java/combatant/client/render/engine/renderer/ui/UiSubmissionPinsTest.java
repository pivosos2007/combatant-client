/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiSubmissionPinsTest {
    @Test
    void discardedRecordingReleasesPinsExactlyOnceWithoutRetirement() {
        try (var resources = new RenderResourceManager()) {
            var pins = new UiSubmissionPins();
            var closed = new AtomicInteger();
            pins.retain(resources, closed::incrementAndGet);
            pins.retain(resources, closed::incrementAndGet);
            assertFalse(resources.hasPendingFrameResources());
            pins.discard();
            pins.discard();
            assertTrue(pins.isEmpty());
            assertEquals(2, closed.get());
            assertFalse(resources.hasPendingFrameResources());
        }
    }

    @Test
    void extractionFrameDoesNotOwnDeferredPins() {
        var closed = new AtomicInteger();
        try (var resources = new RenderResourceManager()) {
            var pins = new UiSubmissionPins();
            pins.retain(resources, closed::incrementAndGet);
            assertFalse(resources.hasPendingFrameResources());
            long extraction = resources.frameId();
            resources.onFramePresented();
            assertEquals(extraction + 1, resources.frameId());
            assertEquals(0, closed.get());
            assertFalse(resources.hasPendingFrameResources());
            assertTrue(pins.transferTo(resources));
            assertTrue(pins.isEmpty());
            assertTrue(resources.hasPendingFrameResources());
            pins.discard();
            assertEquals(0, closed.get());
        }
        assertEquals(1, closed.get());
    }

    @Test
    void replacementBackendCannotAdoptOldRecording() {
        try (var oldBackend = new RenderResourceManager();
             var nextBackend = new RenderResourceManager()) {
            var pins = new UiSubmissionPins();
            var closed = new AtomicInteger();
            pins.retain(oldBackend, closed::incrementAndGet);
            assertFalse(pins.transferTo(nextBackend));
            assertFalse(nextBackend.hasPendingFrameResources());
            assertEquals(0, closed.get());
            pins.discard();
            assertEquals(1, closed.get());
            pins.retain(nextBackend, closed::incrementAndGet);
            assertTrue(pins.transferTo(nextBackend));
            assertTrue(nextBackend.hasPendingFrameResources());
        }
    }

    @Test
    void failedReleaseCannotStrandOtherPinsOrRepeatRelease() {
        try (var resources = new RenderResourceManager()) {
            var pins = new UiSubmissionPins();
            var closed = new AtomicInteger();
            var failure = new AssertionError("release failed");
            pins.retain(resources, () -> { closed.incrementAndGet(); throw failure; });
            pins.retain(resources, closed::incrementAndGet);
            assertSame(failure, assertThrows(AssertionError.class, pins::discard));
            assertTrue(pins.isEmpty());
            pins.discard();
            assertEquals(2, closed.get());
        }
    }
}
