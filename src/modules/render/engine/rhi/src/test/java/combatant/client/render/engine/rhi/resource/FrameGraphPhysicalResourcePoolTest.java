/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import combatant.client.render.engine.framegraph.FrameGraphBufferDescriptor;
import combatant.client.render.engine.framegraph.FrameGraphPhysicalPlan;
import combatant.client.render.engine.framegraph.FrameGraphPhysicalResourceDescriptor;
import combatant.client.render.engine.framegraph.FrameGraphResourceKey;
import combatant.client.render.engine.framegraph.FrameGraphResourceLifetime;
import combatant.client.render.engine.framegraph.FrameGraphTextureDescriptor;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.Std430Type;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import org.junit.jupiter.api.Test;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

final class FrameGraphPhysicalResourcePoolTest {
    private static final Std430StructLayout LAYOUT = Std430StructLayout.builder()
            .member("value", Std430Type.UINT).build();
    private final FrameResourceRetirementQueue retirement = new FrameResourceRetirementQueue();
    private final FrameGraphPhysicalResourcePool pool = new FrameGraphPhysicalResourcePool(retirement, () -> {});
    private final Backend backend = new Backend();
    private final Object scope = new Object();
    private final FrameGraphResourceKey a = FrameGraphResourceKey.transientBuffer("a");
    private final FrameGraphResourceKey b = FrameGraphResourceKey.transientBuffer("b");

    @Test
    void failedInitialMaterializationRetiresCreatedPrefixWithoutRegisteringScope() {
        backend.failAt = 2;
        assertThrows(IllegalStateException.class, () -> pool.materialize(scope,
                plan(allocation(0, a, 1), allocation(1, b, 1)), backend));
        assertFalse(pool.hasScope(scope));
        assertNull(pool.resolve(scope, a));
        assertEquals(1, retirement.backlog());
        assertEquals(0, backend.created.getFirst().closes);
        retirement.drainAll(); // Fixture has no actual GPU work.
        assertEquals(1, backend.created.getFirst().closes);
        backend.failAt = -1;
        pool.materialize(scope, plan(allocation(0, a, 1), allocation(1, b, 1)), backend);
        assertTrue(pool.hasScope(scope));
        assertNotNull(pool.resolve(scope, b));
        pool.close();
        retirement.drainAll();
        assertTrue(backend.created.stream().allMatch(buffer -> buffer.closes == 1));
    }

    @Test
    void failedReplacementPreservesOldBindingsAndValidity() {
        pool.materialize(scope, plan(allocation(0, a, 1)), backend);
        var original = pool.resolve(scope, a);
        pool.markProduced(scope, a);
        backend.failAt = 3;
        assertThrows(IllegalStateException.class, () -> pool.materialize(scope,
                plan(allocation(0, a, 2), allocation(1, b, 1)), backend));
        assertSame(original, pool.resolve(scope, a));
        assertTrue(pool.valid(scope, a));
        assertNull(pool.resolve(scope, b));
        retirement.drainAll();
        assertEquals(0, backend.created.get(0).closes);
        assertEquals(1, backend.created.get(1).closes);
        pool.close();
        retirement.drainAll();
        assertEquals(1, backend.created.get(0).closes);
    }

    @Test
    void swappingCompatiblePhysicalBindingsInvalidatesContentsWithoutReallocation() {
        pool.materialize(scope, plan(allocation(0, a, 1), allocation(1, b, 1)), backend);
        var first = pool.resolve(scope, a);
        var second = pool.resolve(scope, b);
        pool.markProduced(scope, a);
        pool.markProduced(scope, b);
        pool.materialize(scope, plan(allocation(0, a, 1), allocation(1, b, 1)), backend);
        assertTrue(pool.valid(scope, a));
        assertTrue(pool.valid(scope, b));
        pool.materialize(scope, plan(allocation(0, b, 1), allocation(1, a, 1)), backend);
        assertSame(second, pool.resolve(scope, a));
        assertSame(first, pool.resolve(scope, b));
        assertFalse(pool.valid(scope, a));
        assertFalse(pool.valid(scope, b));
        assertEquals(2, backend.created.size());
        assertEquals(0, retirement.backlog());
        pool.close();
        retirement.drainAll();
    }

    @Test
    void duplicateLogicalBindingRetiresStagedEntries() {
        assertThrows(IllegalArgumentException.class, () -> pool.materialize(scope,
                plan(allocation(0, a, 1), allocation(1, a, 1)), backend));
        assertFalse(pool.hasScope(scope));
        assertEquals(2, retirement.backlog());
        retirement.drainAll();
        assertTrue(backend.created.stream().allMatch(buffer -> buffer.closes == 1));
    }

    @Test
    void foreignBackendCannotReplaceScopeOrRetireItsResources() {
        pool.materialize(scope, plan(allocation(0, a, 1)), backend);
        var original = pool.resolve(scope, a);
        var other = new Backend();
        assertThrows(IllegalStateException.class, () -> pool.materialize(scope,
                plan(allocation(0, b, 1)), other));
        assertSame(original, pool.resolve(scope, a));
        assertEquals(0, retirement.backlog());
        assertTrue(other.created.isEmpty());
        pool.close();
        retirement.drainAll();
    }

    @Test
    void bufferCompatibilityIncludesUploadPolicyButIgnoresLabels() {
        var snapshot = new FrameGraphBufferDescriptor(policy("snapshot", false, false));
        var immutable = new FrameGraphBufferDescriptor(policy("static", true, false));
        var append = new FrameGraphBufferDescriptor(policy("append", false, true));
        var descriptors = List.of(snapshot, immutable, append);
        for (int i = 0; i < descriptors.size(); i++) {
            for (int j = 0; j < descriptors.size(); j++) {
                assertEquals(i == j, descriptors.get(i).aliasCompatible(descriptors.get(j)));
            }
        }
        assertTrue(immutable.aliasCompatible(new FrameGraphBufferDescriptor(policy("other", true, false))));
        assertTrue(append.aliasCompatible(new FrameGraphBufferDescriptor(policy("other", false, true))));
    }

    @Test
    void materializationPreservesBothUploadPolicies() {
        pool.materialize(scope, plan(allocation(0, a, policy("static", true, false)),
                allocation(1, b, policy("append", false, true))), backend);
        var immutable = pool.resolve(scope, a).storageBuffer().descriptor();
        var append = pool.resolve(scope, b).storageBuffer().descriptor();
        assertTrue(immutable.staticUpload());
        assertFalse(immutable.appendOnly());
        assertFalse(append.staticUpload());
        assertTrue(append.appendOnly());
        pool.close();
        retirement.drainAll();
    }

    @Test
    void uploadPolicyChangeReplacesAllocationAndInvalidatesContents() {
        pool.materialize(scope, plan(allocation(0, a, policy("snapshot", false, false))), backend);
        var original = pool.resolve(scope, a);
        pool.markProduced(scope, a);
        pool.materialize(scope, plan(allocation(0, a, policy("static", true, false))), backend);
        var immutable = pool.resolve(scope, a);
        assertNotSame(original, immutable);
        assertFalse(pool.valid(scope, a));
        assertEquals(1, retirement.backlog());
        pool.markProduced(scope, a);
        pool.materialize(scope, plan(allocation(0, a, policy("renamed", true, false))), backend);
        assertSame(immutable, pool.resolve(scope, a));
        assertTrue(pool.valid(scope, a));
        pool.materialize(scope, plan(allocation(0, a, policy("append", false, true))), backend);
        assertNotSame(immutable, pool.resolve(scope, a));
        assertFalse(pool.valid(scope, a));
        assertEquals(2, retirement.backlog());
        assertEquals(3, backend.created.size());
        retirement.drainAll();
        assertEquals(1, backend.created.get(0).closes);
        assertEquals(1, backend.created.get(1).closes);
        assertEquals(0, backend.created.get(2).closes);
        pool.close();
        retirement.drainAll();
        assertEquals(1, backend.created.get(2).closes);
    }

    @Test
    void cancellationAndRepeatedReleaseRetireSharedAllocationOnce() {
        var descriptor = new FrameGraphBufferDescriptor(policy("shared", false, false));
        var allocation = new FrameGraphPhysicalPlan.PhysicalAllocationPlan(0, 0,
                FrameGraphResourceLifetime.TRANSIENT, descriptor, List.of(a, b),
                descriptor.approximateByteSize());
        pool.materialize(scope, plan(allocation), backend);
        assertSame(pool.resolve(scope, a), pool.resolve(scope, b));
        pool.markProduced(scope, a);
        pool.markProduced(scope, b);
        assertTrue(pool.valid(scope, a));
        pool.invalidateLogical(scope, a);
        assertFalse(pool.valid(scope, a));
        assertTrue(pool.valid(scope, b));
        pool.beginFrame();
        assertFalse(pool.valid(scope, b));

        pool.releaseScope(scope);
        pool.releaseScope(scope);
        pool.close();
        assertEquals(1, retirement.queued());
        retirement.drainAll();
        assertEquals(1, backend.created.getFirst().closes);
    }

    @Test
    void reallocationRetiresPreviousTargetAndInvalidatesRecordedContents() {
        pool.materialize(scope, plan(allocation(0, a, 1)), backend);
        var original = pool.resolve(scope, a);
        pool.markProduced(scope, a);
        pool.materialize(scope, plan(allocation(0, a, 4)), backend);
        var replacement = pool.resolve(scope, a);
        assertNotSame(original, replacement);
        assertFalse(pool.valid(scope, a));
        assertEquals(1, retirement.queued());
        retirement.drainAll();
        assertEquals(1, backend.created.get(0).closes);
        assertEquals(0, backend.created.get(1).closes);
        pool.close();
        retirement.drainAll();
        assertEquals(1, backend.created.get(1).closes);
    }

    @Test
    void incompatibleTextureFormatReallocatesAndRetiresPreviousAllocation() {
        var colorKey = FrameGraphResourceKey.transientTexture("color");
        var rgba8 = new FrameGraphTextureDescriptor(8, 8, 1, 1, GpuFormat.RGBA8_UNORM,
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, null);
        var rgba16 = new FrameGraphTextureDescriptor(8, 8, 1, 1, GpuFormat.RGBA16_FLOAT,
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, null);
        assertTrue(rgba8.aliasCompatible(new FrameGraphTextureDescriptor(8, 8, 1, 1, GpuFormat.RGBA8_UNORM,
                GpuTexture.USAGE_TEXTURE_BINDING | GpuTexture.USAGE_RENDER_ATTACHMENT, null)));
        assertFalse(rgba8.aliasCompatible(rgba16));

        var textureBackend = new TextureBackend();
        var textureScope = new Object();
        pool.materialize(textureScope, plan(allocation(0, colorKey, rgba8)), textureBackend);
        var original = pool.resolve(textureScope, colorKey);
        pool.markProduced(textureScope, colorKey);
        pool.materialize(textureScope, plan(allocation(0, colorKey, rgba16)), textureBackend);
        var replacement = pool.resolve(textureScope, colorKey);
        assertNotSame(original, replacement);
        assertFalse(pool.valid(textureScope, colorKey));
        assertEquals(1, retirement.queued());
        retirement.drainAll();
        assertEquals(1, textureBackend.created.get(0).closes);
        assertEquals(0, textureBackend.created.get(1).closes);
        pool.close();
        retirement.drainAll();
        assertEquals(1, textureBackend.created.get(1).closes);
    }

    @Test
    void beginFrameClearsTransientValidityAndPreservesPersistentBindings() {
        var persistentKey = FrameGraphResourceKey.persistentBuffer("persistent");
        pool.materialize(scope, plan(allocation(0, persistentKey, 1), allocation(1, a, 1)), backend);
        var persistent = pool.resolve(scope, persistentKey);
        var transientResource = pool.resolve(scope, a);
        pool.markProduced(scope, persistentKey);
        pool.markProduced(scope, a);
        pool.beginFrame();
        assertTrue(pool.valid(scope, persistentKey));
        assertFalse(pool.valid(scope, a));
        pool.materialize(scope, plan(allocation(0, persistentKey, 1), allocation(1, a, 1)), backend);
        assertSame(persistent, pool.resolve(scope, persistentKey));
        assertSame(transientResource, pool.resolve(scope, a));
        assertEquals(2, backend.created.size());
        assertEquals(0, retirement.queued());
        pool.close();
        retirement.drainAll();
    }

    @Test
    void invalidAllocatorResultAndNullAllocatorDoNotPublishScope() {
        assertThrows(IllegalArgumentException.class, () -> pool.materialize(scope,
                plan(allocation(0, a, 1)), (FrameGraphPhysicalResourceAllocator) null));
        backend.returnNull = true;
        assertThrows(IllegalStateException.class, () -> pool.materialize(scope,
                plan(allocation(0, a, 1)), backend));
        assertFalse(pool.hasScope(scope));
        assertEquals(0, retirement.backlog());
        assertEquals(0, backend.created.size());
    }

    private static StorageBufferDescriptor policy(String label, boolean staticUpload, boolean appendOnly) {
        return new StorageBufferDescriptor(label, LAYOUT, 1, StorageAccess.READ_ONLY,
                false, false, staticUpload, appendOnly);
    }

    private static FrameGraphPhysicalPlan plan(FrameGraphPhysicalPlan.PhysicalAllocationPlan... allocations) {
        return new FrameGraphPhysicalPlan(List.of(), List.of(allocations), null);
    }

    private static FrameGraphPhysicalPlan.PhysicalAllocationPlan allocation(int id, FrameGraphResourceKey key,
                                                                           int capacity) {
        return allocation(id, key, new StorageBufferDescriptor(
                key.name(), LAYOUT, capacity, StorageAccess.READ_WRITE, false, false));
    }

    private static FrameGraphPhysicalPlan.PhysicalAllocationPlan allocation(int id, FrameGraphResourceKey key,
                                                                           StorageBufferDescriptor buffer) {
        return allocation(id, key, new FrameGraphBufferDescriptor(buffer));
    }

    private static FrameGraphPhysicalPlan.PhysicalAllocationPlan allocation(int id, FrameGraphResourceKey key,
                                                                           FrameGraphPhysicalResourceDescriptor descriptor) {
        return new FrameGraphPhysicalPlan.PhysicalAllocationPlan(id, id, key.lifetime(), descriptor,
                List.of(key), descriptor.approximateByteSize());
    }

    /** Exercises the pool allocation boundary without initializing RenderSystem. */
    private static final class Backend implements FrameGraphPhysicalResourceAllocator {
        final ArrayList<Buffer> created = new ArrayList<>();
        int attempts;
        int failAt = -1;
        boolean returnNull;

        @Override
        public FrameGraphPhysicalResource allocate(int allocationId,
                                                   FrameGraphPhysicalResourceDescriptor descriptor,
                                                   String label,
                                                   FrameResourceRetirementQueue retirementQueue) {
            if (returnNull) return null;
            if (!(descriptor instanceof FrameGraphBufferDescriptor bufferDescriptor))
                throw new IllegalArgumentException("Unsupported test descriptor: " + descriptor);
            if (++attempts == failAt) throw new IllegalStateException("injected allocation failure");
            var buffer = new Buffer(bufferDescriptor.buffer());
            created.add(buffer);
            return new FrameGraphPhysicalResource(allocationId, descriptor, null, null, buffer, null, buffer);
        }
    }

    private static final class TextureBackend implements FrameGraphPhysicalResourceAllocator {
        final ArrayList<Owned> created = new ArrayList<>();

        @Override
        public FrameGraphPhysicalResource allocate(int allocationId,
                                                   FrameGraphPhysicalResourceDescriptor descriptor,
                                                   String label,
                                                   FrameResourceRetirementQueue retirementQueue) {
            if (!(descriptor instanceof FrameGraphTextureDescriptor)) {
                throw new IllegalArgumentException("Unsupported test descriptor: " + descriptor);
            }
            var owned = new Owned();
            created.add(owned);
            return new FrameGraphPhysicalResource(allocationId, descriptor, null, null, null, null, owned);
        }
    }

    private static final class Owned implements AutoCloseable {
        int closes;

        @Override
        public void close() {
            closes++;
        }
    }

    private static final class Buffer implements RhiStorageBuffer {
        private final StorageBufferDescriptor descriptor;
        int closes;

        Buffer(StorageBufferDescriptor descriptor) { this.descriptor = descriptor; }
        @Override public StorageBufferDescriptor descriptor() { return descriptor; }
        @Override public void upload(ByteBuffer source, long destinationOffset) { throw new AssertionError("upload"); }
        @Override public void close() { closes++; }
    }
}
