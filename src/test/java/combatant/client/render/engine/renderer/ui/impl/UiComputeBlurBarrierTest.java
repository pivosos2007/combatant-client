/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.impl;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier.Access;
import combatant.client.render.engine.rhi.shader.RhiResourceBarrier.Stage;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.StorageImageDescriptor;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class UiComputeBlurBarrierTest {
    @Test
    void firstChainDependsOnActualSourceProducer() {
        for (var producer : Stage.values()) {
            var barrier = UiComputeBlurBackend.chainStartBarrier(producer, false);
            assertEquals(producer, barrier.sourceStage());
            assertEquals(Access.WRITE, barrier.sourceAccess());
            assertEquals(Stage.COMPUTE, barrier.destinationStage());
            assertEquals(Access.READ, barrier.destinationAccess());
            assertTrue(barrier.images().isEmpty());
            assertTrue(barrier.buffers().isEmpty());
        }
        assertEquals(Stage.GRAPHICS,
                UiComputeBlurBackend.chainStartBarrier(null, false).sourceStage());
    }

    @Test
    void reusedPyramidOrdersPriorReadersEvenForTransferSource() {
        for (var producer : Stage.values()) {
            var barrier = UiComputeBlurBackend.chainStartBarrier(producer, true);
            assertEquals(Stage.ALL, barrier.sourceStage());
            assertEquals(Access.READ_WRITE, barrier.sourceAccess());
            assertEquals(Stage.COMPUTE, barrier.destinationStage());
            assertEquals(Access.READ_WRITE, barrier.destinationAccess());
            assertTrue(barrier.images().isEmpty());
            assertTrue(barrier.buffers().isEmpty());
        }
    }

    @Test
    void downLevelDependencyIncludesSubsequentUpLevelOverwrite() {
        var image = new RhiStorageImage() {
            @Override public StorageImageDescriptor descriptor() { throw new AssertionError("GPU descriptor requested"); }
            @Override public GpuTextureView view() { throw new AssertionError("GPU view requested"); }
            @Override public void close() { throw new AssertionError("Borrowed image closed"); }
        };
        var barrier = UiComputeBlurBackend.levelReadyBarrier(image);
        assertEquals(Stage.COMPUTE, barrier.sourceStage());
        assertEquals(Access.WRITE, barrier.sourceAccess());
        assertEquals(Stage.COMPUTE, barrier.destinationStage());
        assertEquals(Access.READ_WRITE, barrier.destinationAccess());
        assertEquals(1, barrier.images().size());
        assertSame(image, barrier.images().getFirst());
        assertTrue(barrier.buffers().isEmpty());
    }
}
