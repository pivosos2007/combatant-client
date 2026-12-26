/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.ComputePipelineDescriptor;
import combatant.client.render.engine.rhi.shader.RhiComputePipeline;
import combatant.client.render.engine.rhi.shader.ShaderResourceLayout;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

final class NativeComputePipelineCacheTest {
    private static ComputePipelineDescriptor descriptor(String name) {
        return new ComputePipelineDescriptor(name, Identifier.fromNamespaceAndPath("test", "shaders/" + name + ".comp"),
                ShaderResourceLayout.EMPTY);
    }

    private static final class Pipeline implements RhiComputePipeline {
        int closes;
        @Override public String label() { return "test-compute"; }
        @Override public void close() { closes++; }
    }

    private static AdvancedShaderBackend backend(Function<ComputePipelineDescriptor, RhiComputePipeline> create) {
        return (AdvancedShaderBackend) Proxy.newProxyInstance(AdvancedShaderBackend.class.getClassLoader(),
                new Class<?>[]{AdvancedShaderBackend.class}, (proxy, method, args) -> {
                    if (!method.getName().equals("createComputePipeline")) throw new AssertionError(method);
                    return create.apply((ComputePipelineDescriptor) args[0]);
                });
    }

    @Test void cachesSuccessfulPipelinesAndRejectsBackendReplacement() {
        var cache = new NativeComputePipelineCache();
        var queue = new FrameResourceRetirementQueue();
        var descriptor = descriptor("cull");
        var created = new ArrayList<Pipeline>();
        var backend = backend(d -> {
            var pipeline = new Pipeline();
            created.add(pipeline);
            return pipeline;
        });
        var other = backend(d -> { throw new AssertionError("must not create another backend's pipeline"); });

        var first = cache.acquire(backend, descriptor);
        assertNotNull(first);
        assertSame(first, cache.acquire(backend, descriptor));
        assertEquals(1, created.size());
        assertThrows(IllegalArgumentException.class, () -> cache.acquire(other, descriptor));
        assertSame(first, cache.acquire(backend, descriptor));

        cache.retireAll(queue);
        assertEquals(1, queue.backlog());
        queue.drainAll();
        assertEquals(1, created.getFirst().closes);
        cache.retireAll(queue);
        assertEquals(1, created.getFirst().closes);
    }

    @Test void cachesExplicitUnsupportedResultsWithoutRetryingEveryCall() {
        var cache = new NativeComputePipelineCache();
        var queue = new FrameResourceRetirementQueue();
        var descriptor = descriptor("unsupported");
        int[] attempts = {0};
        var backend = backend(d -> {
            attempts[0]++;
            throw new UnsupportedOperationException("compute unavailable");
        });

        assertNull(cache.acquire(backend, descriptor));
        assertNull(cache.acquire(backend, descriptor));
        assertEquals(1, attempts[0]);
        cache.retireAll(queue);
        queue.drainAll();
        assertEquals(1, attempts[0]);
    }

    @Test void compileFailureIsNotCachedAndNullPipelinesAreRejected() {
        var cache = new NativeComputePipelineCache();
        var descriptor = descriptor("broken");
        var failures = List.<RuntimeException>of(
                new IllegalStateException("shader failed"),
                new IllegalArgumentException("null backend result"));
        int[] attempts = {0};
        var backend = backend(d -> {
            throw failures.get(Math.min(attempts[0]++, failures.size() - 1));
        });

        assertThrows(IllegalStateException.class, () -> cache.acquire(backend, descriptor));
        IllegalArgumentException nullResult = assertThrows(IllegalArgumentException.class,
                () -> cache.acquire(backend, descriptor));
        assertTrue(nullResult.getMessage().contains("null"));
        assertEquals(2, attempts[0]);
        assertThrows(IllegalArgumentException.class, () -> cache.acquire(null, descriptor));
        assertThrows(IllegalArgumentException.class, () -> cache.acquire(backend, null));
    }
}
