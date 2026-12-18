/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui;

import combatant.client.render.engine.renderer.ui.clip.UiClipSnapshot;
import combatant.client.render.engine.rhi.scissor.GlobalScissorState;
import combatant.client.render.helpers.ScissorFunction;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiSpatialClipTest {
    @Test
    void disjointAndEmptyScissorsHaveNoCoverage() {
        assertFalse(UiSpatialClip.intersects(new GlobalScissorState.Snapshot(320, 0, 10, 10), 320, 180));
        assertFalse(UiSpatialClip.intersects(new GlobalScissorState.Snapshot(0, 180, 10, 10), 320, 180));
        assertFalse(UiSpatialClip.intersects(new GlobalScissorState.Snapshot(0, 0, 0, 10), 320, 180));
        assertTrue(UiSpatialClip.intersects(new GlobalScissorState.Snapshot(319, 179, 10, 10), 320, 180));
        assertTrue(UiSpatialClip.intersects(null, 320, 180));
        assertFalse(UiSpatialClip.intersects(null, 0, 180));
    }

    @Test
    void detachedProducerMayInstallLocalScissorAndRestoresAncestorsOnFailure() {
        ScissorFunction.withReplayScope(() -> {
            GlobalScissorState.push(2, 4, 100, 100);
            var ancestor = GlobalScissorState.snapshot();
            GlobalScissorState.push(10, 20, 40, 50);
            var parent = GlobalScissorState.snapshot();
            assertThrows(IllegalStateException.class, () -> UiSpatialClip.unclipped(() -> {
                assertNull(GlobalScissorState.snapshot());
                assertFalse(ScissorFunction.currentSnapshot().active());
                GlobalScissorState.push(1, 2, 3, 4);
                assertEquals(new GlobalScissorState.Snapshot(1, 2, 3, 4), GlobalScissorState.snapshot());
                throw new IllegalStateException("producer failed");
            }));
            assertEquals(parent, GlobalScissorState.snapshot());
            GlobalScissorState.pop();
            assertEquals(ancestor, GlobalScissorState.snapshot());
        });
    }

    @Test
    void finalMaskUsesItsOwnFramePoolSlot() {
        var mask = UiSpatialClip.descriptor(320, 180);
        assertNotEquals(mask.logicalKey(), UiCoverageMask.descriptor(320, 180, false).logicalKey());
        assertNotEquals(mask.logicalKey(), UiSpatialLayers.descriptor(320, 180, 0).logicalKey());
        try (var source = new UiIsolatedSourceStack().enter()) {
            assertNotEquals(mask.logicalKey(), source.descriptor(320, 180).logicalKey());
            assertEquals(mask.compatibilityKey(), source.descriptor(320, 180).compatibilityKey());
        }
        assertNotEquals(mask.compatibilityKey(), UiEmissionTransport.descriptor(320, 180, false).compatibilityKey());
        assertNotEquals(mask.compatibilityKey(), UiSpatialClip.descriptor(640, 360).compatibilityKey());
    }

    @Test
    void inactiveClipDoesNotDetachScopesOrRequireAViewport() {
        var clip = new UiSpatialClip(UiClipSnapshot.NONE, null, null);
        assertFalse(clip.active());
        clip.withUnclipped(() -> assertFalse(clip.active()));
        assertDoesNotThrow(() -> clip.requireViewport(null));
    }
}
