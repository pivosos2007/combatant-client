/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class ResourcePoolLifecycleTest {
    private static final class FakeGpuTexture implements GpuTexture {
        private final String label;
        private boolean closed;
        private boolean throwOnClose;

        FakeGpuTexture(String label, boolean throwOnClose) {
            this.label = label;
            this.throwOnClose = throwOnClose;
        }

        @Override public int getWidth(int mip) { return 16; }
        @Override public int getHeight(int mip) { return 16; }
        @Override public int getDepthOrLayers() { return 1; }
        @Override public int getMipLevels() { return 1; }
        @Override public GpuFormat getFormat() { return GpuFormat.RGBA8_UNORM; }
        @Override public int usage() { return USAGE_TEXTURE_BINDING; }
        @Override public String getLabel() { return label; }
        @Override public boolean isClosed() { return closed; }

        @Override
        public void close() {
            if (throwOnClose) {
                throw new IllegalStateException("close failed for " + label);
            }
            closed = true;
        }
    }

    @Test
    void temporaryTargetRegistryPreventsDoubleReleaseAndDestroysBorrowedTargetsOnCloseAll() {
        TemporaryTargetRegistry<StringBuilder> registry = new TemporaryTargetRegistry<>();
        StringBuilder pooledTarget = new StringBuilder("target-1");
        registry.recordBorrowed(pooledTarget, "key-a");
        assertEquals(1, registry.borrowedCount());

        assertTrue(registry.release(pooledTarget, "fallback"));
        assertFalse(registry.release(pooledTarget, "fallback"));
        assertEquals(1, registry.queuedCount());
        assertEquals(0, registry.borrowedCount());

        StringBuilder reused = registry.poll("key-a");
        assertSame(pooledTarget, reused);
        assertEquals(0, registry.queuedCount());
        assertEquals(1, registry.borrowedCount());

        StringBuilder borrowedSecond = new StringBuilder("target-2");
        registry.recordBorrowed(borrowedSecond, "key-b");
        assertEquals(2, registry.borrowedCount());

        List<StringBuilder> destroyed = new ArrayList<>();
        registry.closeAll(destroyed::add);
        assertEquals(2, destroyed.size());
        assertTrue(destroyed.contains(pooledTarget));
        assertTrue(destroyed.contains(borrowedSecond));
        assertEquals(0, registry.queuedCount());
        assertEquals(0, registry.borrowedCount());

        // Subsequent release of a target already destroyed while borrowed must NOT re-pool it.
        assertFalse(registry.release(pooledTarget, "fallback"));
        assertFalse(registry.release(borrowedSecond, "fallback"));
        assertEquals(0, registry.queuedCount());
    }

    @Test
    void temporaryTargetRegistryCloseAllContinuesPastReleaserFailure() {
        TemporaryTargetRegistry<String> registry = new TemporaryTargetRegistry<>();
        registry.recordBorrowed("pooled-bad", "k1");
        assertTrue(registry.release("pooled-bad", "fallback"));
        registry.recordBorrowed("borrowed-good", "k2");

        List<String> attempted = new ArrayList<>();
        registry.closeAll(target -> {
            attempted.add(target);
            if ("pooled-bad".equals(target)) {
                throw new IllegalStateException("destroy boom");
            }
        });

        assertEquals(List.of("pooled-bad", "borrowed-good"), attempted);
        assertEquals(0, registry.queuedCount());
        assertEquals(0, registry.borrowedCount());
    }

    @Test
    void texturePoolDeduplicatesRetirementsAndIsolatesCloseFailures() {
        ResourceLeakTracker leaks = new ResourceLeakTracker();
        FrameResourceRetirementQueue queue = new FrameResourceRetirementQueue();
        TexturePool pool = new TexturePool(leaks, queue);

        FakeGpuTexture bad = new FakeGpuTexture("bad", true);
        FakeGpuTexture good1 = new FakeGpuTexture("good-1", false);
        FakeGpuTexture good2 = new FakeGpuTexture("good-2", false);
        pool.register(bad);
        pool.register(good1);
        pool.register(good2);
        assertEquals(3, leaks.liveCount());

        pool.retire(bad);
        pool.retire(bad);
        pool.retire(good1);
        pool.retire(good2);
        pool.retire(null);
        assertEquals(3L, pool.retirements());
        assertEquals(3, pool.backlog());

        queue.drain(0);
        queue.drain(-5);
        // Unsealed retirements wait for the shared frame fence; budget alone closes nothing.
        queue.drain(2);
        assertEquals(3, pool.backlog());
        assertEquals(3, leaks.liveCount());

        // Teardown drain: hits throwing `bad` first, still must close the rest, then reports aggregated failure.
        assertThrows(IllegalStateException.class, queue::drainAll);
        assertTrue(good1.isClosed());
        assertTrue(good2.isClosed());
        assertEquals(0, pool.backlog());
        assertEquals(0, leaks.liveCount());
        assertEquals(3L, pool.closes());
    }
}
