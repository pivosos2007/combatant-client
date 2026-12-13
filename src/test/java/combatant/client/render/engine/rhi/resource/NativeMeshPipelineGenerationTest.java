/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import combatant.client.render.engine.rhi.pipeline.VertexLayoutSpec;
import combatant.client.render.engine.rhi.shader.*;
import combatant.client.render.engine.vertex.CombatantVertexFormats;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

final class NativeMeshPipelineGenerationTest {
    private static MeshPipelineDescriptor descriptor(String name) {
        return new MeshPipelineDescriptor(name,
                Identifier.fromNamespaceAndPath("test", "shaders/ui.vert"),
                Identifier.fromNamespaceAndPath("test", "shaders/" + name + ".frag"),
                VertexLayoutSpec.of("test-generation", CombatantVertexFormats.POS2_LOCAL_COLOR_RECT_PARAMS5,
                        PrimitiveTopology.TRIANGLES), ShaderResourceLayout.EMPTY, AdvancedBlendMode.ALPHA,
                AdvancedDepthMode.DISABLED, AdvancedCullMode.NONE, List.of(GpuFormat.RGBA8_UNORM), null, 1);
    }

    private static final class Pipeline implements RhiMeshPipeline {
        int closes;
        @Override public String label() { return "test"; }
        @Override public int controlPoints() { return 0; }
        @Override public void close() { closes++; }
    }

    private static AdvancedShaderBackend backend(Function<MeshPipelineDescriptor, RhiMeshPipeline> create) {
        return (AdvancedShaderBackend) Proxy.newProxyInstance(AdvancedShaderBackend.class.getClassLoader(),
                new Class<?>[]{AdvancedShaderBackend.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("createMeshPipeline")) throw new AssertionError(method);
                    return create.apply((MeshPipelineDescriptor) args[0]);
                });
    }

    @Test void compileFailureDoesNotPublishPartialGenerationOrRetireOldHandles() {
        var cache = new NativeMeshPipelineCache();
        var queue = new FrameResourceRetirementQueue();
        var old = descriptor("old");
        var first = descriptor("first");
        var invalid = descriptor("invalid");
        var previous = new Pipeline();
        var staged = new Pipeline();
        var backend = backend(d -> {
            if (d.equals(old)) return previous;
            if (d.equals(first)) return staged;
            throw new IllegalStateException("shader compilation failed");
        });
        assertSame(previous, cache.acquire(backend, old));
        assertThrows(IllegalStateException.class, () -> cache.replaceGeneration(backend, List.of(first, invalid), queue));
        assertEquals(1, staged.closes);
        assertSame(previous, cache.acquire(backend, old));
        assertEquals(0, previous.closes);
        assertEquals(0, queue.backlog());
        cache.retireAll(queue);
        queue.drainAll();
        assertEquals(1, previous.closes);
    }

    @Test void successPublishesNewHandlesOnceAndRetiresPreviousThroughQueue() {
        var cache = new NativeMeshPipelineCache();
        var queue = new FrameResourceRetirementQueue();
        var descriptor = descriptor("same");
        var missing = descriptor("unsupported");
        var compiled = new ArrayList<Pipeline>();
        int[] rejected = {0};
        var backend = backend(d -> {
            if (d.equals(missing)) { rejected[0]++; throw new UnsupportedOperationException("test device limit"); }
            var pipeline = new Pipeline();
            compiled.add(pipeline);
            return pipeline;
        });
        var previous = cache.acquire(backend, descriptor);
        var stats = cache.replaceGeneration(backend, List.of(descriptor, descriptor, missing, missing), queue);
        assertEquals(1, stats.compiled());
        assertEquals(1, stats.unsupported());
        assertEquals(2, compiled.size());
        assertEquals(1, rejected[0]);
        assertNotSame(previous, cache.acquire(backend, descriptor));
        assertSame(compiled.get(1), cache.acquire(backend, descriptor));
        assertNull(cache.acquire(backend, missing));
        assertEquals(1, rejected[0]);
        assertEquals(1, queue.backlog());
        assertEquals(0, compiled.get(0).closes);
        queue.drainAll();
        assertEquals(1, compiled.get(0).closes);
        assertEquals(0, compiled.get(1).closes);
        cache.retireAll(queue);
        queue.drainAll();
        assertEquals(1, compiled.get(1).closes);
    }

    @Test void rejectsReplacementFromAnotherBackendBeforeCreatingAnyHandles() {
        var cache = new NativeMeshPipelineCache();
        var queue = new FrameResourceRetirementQueue();
        var descriptor = descriptor("owned");
        var previous = new Pipeline();
        var owner = backend(d -> previous);
        var other = backend(d -> { throw new AssertionError("must not create another backend's pipeline"); });
        cache.acquire(owner, descriptor);
        assertThrows(IllegalArgumentException.class, () -> cache.replaceGeneration(other, List.of(descriptor), queue));
        assertSame(previous, cache.acquire(owner, descriptor));
        assertEquals(0, queue.backlog());
        cache.retireAll(queue);
        queue.drainAll();
    }
}
