/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.core.CombatantRenderSystem;
import combatant.client.render.engine.core.ViewportContext;
import combatant.client.render.engine.renderer.ui.context.UiLayer;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class UiDeferredActionOrderingTest {
    @Test
    void callbackSeparatesPendingRecordingWithoutEndingOuterBatch() throws ReflectiveOperationException {
        var ui = CombatantRenderSystem.ui();
        UiDeferredScheduler.discardPending();
        ui.discardPending();
        var viewportField = ViewportContext.class.getDeclaredField("current");
        viewportField.setAccessible(true);
        var previousViewport = viewportField.get(null);
        viewportField.set(null, new ViewportContext(100, 100, 1, 100, 100, 1,
                ViewportContext.ProjectionMode.CUSTOM, new Matrix4f()));
        try {
            UiDeferredScheduler.beginExtractFrame();
            UiDeferredScheduler.withLayer(UiLayer.AFTER_VANILLA_GUI, () -> {
                var before = ui.batcher();
                before.begin();
                // A real ordered item-batch entry is sufficient to exercise extraction without GPU work.
                var earlier = before.getOrCreateItemBatch(null);
                assertNotNull(earlier);
                assertTrue(before.hasPendingWork());

                Runnable callback = () -> fail("callback must not execute during extraction");
                UiDeferredScheduler.deferAction(callback);
                var after = ui.batcher();
                assertNotSame(before, after);
                assertTrue(after.isActive());
                assertFalse(after.hasPendingWork());

                // An empty open batch must not be detached just to enqueue another callback.
                Runnable second = () -> fail("second callback must not execute during extraction");
                UiDeferredScheduler.deferAction(second);
                assertSame(after, ui.batcher());
                var later = after.getOrCreateItemBatch(null);
                assertNotNull(later);
                assertNotSame(earlier, later);
                after.flush(true);
            });

            var queue = recordedSubmits();
            assertEquals(4, queue.size());
            var before = assertInstanceOf(DeferredOrderedSubmit.class, queue.get(0));
            assertInstanceOf(DeferredActionSubmit.class, queue.get(1));
            assertInstanceOf(DeferredActionSubmit.class, queue.get(2));
            var after = assertInstanceOf(DeferredOrderedSubmit.class, queue.get(3));
            assertNotSame(before.batcher(), after.batcher());
            assertEquals(1, before.batcher().order.size());
            assertEquals(1, after.batcher().order.size());
            for (var entry : queue) assertEquals(UiLayer.AFTER_VANILLA_GUI, entry.layer());
            assertFalse(ui.batcher().isActive());
        } finally {
            UiDeferredScheduler.discardPending();
            ui.discardPending();
            viewportField.set(null, previousViewport);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<Deferred2DSubmit> recordedSubmits() throws ReflectiveOperationException {
        var field = UiDeferredScheduler.class.getDeclaredField("RECORDING");
        field.setAccessible(true);
        return List.copyOf((List<Deferred2DSubmit>) field.get(null));
    }
}
