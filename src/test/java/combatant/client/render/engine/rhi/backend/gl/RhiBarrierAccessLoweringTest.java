/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.backend.gl;

import combatant.client.render.engine.rhi.shader.RhiResourceBarrier;
import org.junit.jupiter.api.Test;
import org.lwjgl.opengl.GL42C;
import org.lwjgl.opengl.GL43C;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class RhiBarrierAccessLoweringTest {
    @Test
    void typedAccessesLowerToNarrowOpenGlBarrierBits() throws Exception {
        var core43 = GlTestCapabilities.create(Set.of("OpenGL43"), Set.of());
        assertEquals(GL42C.GL_COMMAND_BARRIER_BIT, bits(RhiResourceBarrier.Access.INDIRECT_READ, core43));
        assertEquals(GL42C.GL_VERTEX_ATTRIB_ARRAY_BARRIER_BIT, bits(RhiResourceBarrier.Access.VERTEX_READ, core43));
        assertEquals(GL42C.GL_ELEMENT_ARRAY_BARRIER_BIT, bits(RhiResourceBarrier.Access.INDEX_READ, core43));
        assertEquals(GL42C.GL_UNIFORM_BARRIER_BIT, bits(RhiResourceBarrier.Access.UNIFORM_READ, core43));
        assertEquals(GL42C.GL_TEXTURE_FETCH_BARRIER_BIT, bits(RhiResourceBarrier.Access.SAMPLED_READ, core43));
        assertEquals(GL43C.GL_SHADER_STORAGE_BARRIER_BIT, bits(RhiResourceBarrier.Access.STORAGE_READ, core43));
        assertEquals(GL43C.GL_SHADER_STORAGE_BARRIER_BIT, bits(RhiResourceBarrier.Access.STORAGE_WRITE, core43));
        assertEquals(GL43C.GL_SHADER_STORAGE_BARRIER_BIT, bits(RhiResourceBarrier.Access.STORAGE_READ_WRITE, core43));
        assertEquals(GL42C.GL_FRAMEBUFFER_BARRIER_BIT, bits(RhiResourceBarrier.Access.ATTACHMENT_READ, core43));
        assertEquals(GL42C.GL_FRAMEBUFFER_BARRIER_BIT, bits(RhiResourceBarrier.Access.ATTACHMENT_WRITE, core43));
        assertEquals(GL42C.GL_FRAMEBUFFER_BARRIER_BIT, bits(RhiResourceBarrier.Access.DEPTH_READ, core43));
        assertEquals(GL42C.GL_FRAMEBUFFER_BARRIER_BIT, bits(RhiResourceBarrier.Access.DEPTH_WRITE, core43));
        assertEquals(GL42C.GL_TEXTURE_UPDATE_BARRIER_BIT | GL42C.GL_BUFFER_UPDATE_BARRIER_BIT,
                bits(RhiResourceBarrier.Access.TRANSFER_READ, core43));
        assertEquals(GL42C.GL_TEXTURE_UPDATE_BARRIER_BIT | GL42C.GL_BUFFER_UPDATE_BARRIER_BIT,
                bits(RhiResourceBarrier.Access.TRANSFER_WRITE, core43));
    }

    @Test
    void storageAccessStillRespectsOpenGlSsboCapability() throws Exception {
        var core42 = GlTestCapabilities.create(Set.of("OpenGL42"), Set.of());
        var core43 = GlTestCapabilities.create(Set.of("OpenGL43"), Set.of());
        var storage = barrier(RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Stage.COMPUTE,
                RhiResourceBarrier.Access.STORAGE_WRITE, RhiResourceBarrier.Access.STORAGE_READ, List.of());
        assertEquals(0, GlAdvancedShaderBackend.memoryBarrierBits(storage, core42) & GL43C.GL_SHADER_STORAGE_BARRIER_BIT);
        assertNotEquals(0, GlAdvancedShaderBackend.memoryBarrierBits(storage, core43) & GL43C.GL_SHADER_STORAGE_BARRIER_BIT);
        var baseline = GlTestCapabilities.create(Set.of("OpenGL33"), Set.of());
        assertThrows(UnsupportedOperationException.class,
                () -> GlAdvancedShaderBackend.requiresMemoryBarrier(storage, baseline));
        assertFalse(GlAdvancedShaderBackend.requiresMemoryBarrier(
                barrier(RhiResourceBarrier.Stage.GRAPHICS, RhiResourceBarrier.Stage.VERTEX,
                        RhiResourceBarrier.Access.ATTACHMENT_WRITE, RhiResourceBarrier.Access.SAMPLED_READ,
                        List.of()), baseline));
    }

    private static int bits(RhiResourceBarrier.Access destination, org.lwjgl.opengl.GLCapabilities caps) {
        return GlAdvancedShaderBackend.memoryBarrierBits(barrier(
                RhiResourceBarrier.Stage.COMPUTE, RhiResourceBarrier.Stage.GRAPHICS,
                RhiResourceBarrier.Access.STORAGE_WRITE, destination, List.of()), caps);
    }

    private static RhiResourceBarrier barrier(RhiResourceBarrier.Stage sourceStage,
                                              RhiResourceBarrier.Stage destinationStage,
                                              RhiResourceBarrier.Access source,
                                              RhiResourceBarrier.Access destination,
                                              List<?> buffers) {
        @SuppressWarnings("unchecked")
        var storageBuffers = (List<combatant.client.render.engine.rhi.shader.RhiStorageBuffer>) buffers;
        return new RhiResourceBarrier(sourceStage, source, destinationStage, destination, storageBuffers, List.of());
    }
}
