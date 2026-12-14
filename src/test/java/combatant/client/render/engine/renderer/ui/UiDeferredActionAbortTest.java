/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.command.UiCommandKind;
import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.renderer.ui.clip.UiScissorSnapshot;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import combatant.client.render.engine.rhi.resource.RenderResourceManager;
import combatant.client.render.helpers.ClipFunction;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class UiDeferredActionAbortTest {
    @Test
    void failedActionCancelsAllUnsubmittedRecordingButNotTransferredPins() {
        var ui = CombatantRenderSystem.ui();
        ui.discardPending();
        var pendingClosed = new AtomicInteger();
        var transferredClosed = new AtomicInteger();
        var failure = new IllegalStateException("callback failed");
        try (var resources = new RenderResourceManager()) {
            var transferred = new UiSubmissionPins();
            transferred.retain(resources, transferredClosed::incrementAndGet);
            assertTrue(transferred.transferTo(resources));
            try {
                var action = action(() -> {
                    ui.batcher().begin();
                    assertNotNull(ui.batcher().getOrCreateItemBatch(null));
                    ui.batcher().retainSubmissionBorrow(resources, pendingClosed::incrementAndGet);
                    ui.record(UiCommandKind.ITEM);
                    ui.submitOrdered(ui.batcher(), false);
                    ui.submitImmediate("abandoned callback", 1, (frame, rhi) -> fail("stale work"));
                    assertTrue(ui.batcher().hasPendingWork());
                    assertTrue(ui.hasPendingCommands());
                    throw failure;
                });
                assertSame(failure, assertThrows(IllegalStateException.class, action::submit));
                assertClean(ui);
                assertEquals(1, pendingClosed.get());
                assertEquals(0, transferredClosed.get());
                assertTrue(resources.hasPendingFrameResources());
                ui.batcher().begin();
                assertNotNull(ui.batcher().getOrCreateItemBatch(null));
                assertEquals(1, ui.batcher().order.size());
                ui.discardPending();
                assertClean(ui);
                assertEquals(1, pendingClosed.get());
                assertEquals(0, transferredClosed.get());
            } finally {
                ui.discardPending();
            }
        }
        assertEquals(1, transferredClosed.get());
    }

    @Test
    void pinReleaseErrorCannotMaskOriginalFailureOrKeepBatchActive() {
        var ui = CombatantRenderSystem.ui();
        ui.discardPending();
        var closed = new AtomicInteger();
        var failure = new IllegalArgumentException("action failed");
        var cleanup = new AssertionError("pin close failed");
        try (var resources = new RenderResourceManager()) {
            try {
                var action = action(() -> {
                    ui.batcher().begin();
                    ui.batcher().retainSubmissionBorrow(resources, () -> {
                        closed.incrementAndGet();
                        throw cleanup;
                    });
                    ui.batcher().retainSubmissionBorrow(resources, closed::incrementAndGet);
                    throw failure;
                });
                assertSame(failure, assertThrows(IllegalArgumentException.class, action::submit));
                assertArrayEquals(new Throwable[]{cleanup}, failure.getSuppressed());
                assertClean(ui);
                assertEquals(2, closed.get());
                ui.discardPending();
                assertEquals(2, closed.get());
            } finally {
                ui.discardPending();
            }
        }
    }

    private static DeferredActionSubmit action(Runnable action) {
        return new DeferredActionSubmit(UiLayer.AFTER_VANILLA_GUI, null,
                UiScissorSnapshot.NONE, UiClipSnapshot.NONE, action);
    }

    private static void assertClean(UiRendererSubsystem ui) {
        assertFalse(ui.batcher().isActive());
        assertFalse(ui.batcher().isFlushing());
        assertFalse(ui.batcher().hasPendingWork());
        assertFalse(ui.hasPendingCommands());
        assertFalse(ui.batchStats().isActive());
        assertEquals(0, ui.semanticCommands().size());
        assertSame(UiClipSnapshot.NONE, ClipFunction.currentSnapshot());
    }
}
