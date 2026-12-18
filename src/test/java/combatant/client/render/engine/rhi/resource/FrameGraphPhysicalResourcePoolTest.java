/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.resource;

import combatant.client.render.engine.framegraph.FrameGraphBufferDescriptor;
import combatant.client.render.engine.framegraph.FrameGraphPhysicalPlan;
import combatant.client.render.engine.framegraph.FrameGraphResourceKey;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.AdvancedShaderBackend;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.Std430Type;
import combatant.client.render.engine.rhi.shader.StorageAccess;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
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
                plan(allocation(0, a, 1), allocation(1, b, 1)), backend.rhi));
        assertFalse(pool.hasScope(scope));
        assertNull(pool.resolve(scope, a));
        assertEquals(1, retirement.backlog());
        assertEquals(0, backend.created.getFirst().closes);
        retirement.drainAll(); // Fixture has no actual GPU work.
        assertEquals(1, backend.created.getFirst().closes);
        backend.failAt = -1;
        pool.materialize(scope, plan(allocation(0, a, 1), allocation(1, b, 1)), backend.rhi);
        assertTrue(pool.hasScope(scope));
        assertNotNull(pool.resolve(scope, b));
        pool.close();
        retirement.drainAll();
        assertTrue(backend.created.stream().allMatch(buffer -> buffer.closes == 1));
    }

    @Test
    void failedReplacementPreservesOldBindingsAndValidity() {
        pool.materialize(scope, plan(allocation(0, a, 1)), backend.rhi);
        var original = pool.resolve(scope, a);
        pool.markProduced(scope, a);
        backend.failAt = 3;
        assertThrows(IllegalStateException.class, () -> pool.materialize(scope,
                plan(allocation(0, a, 2), allocation(1, b, 1)), backend.rhi));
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
        pool.materialize(scope, plan(allocation(0, a, 1), allocation(1, b, 1)), backend.rhi);
        var first = pool.resolve(scope, a);
        var second = pool.resolve(scope, b);
        pool.markProduced(scope, a);
        pool.markProduced(scope, b);
        pool.materialize(scope, plan(allocation(0, a, 1), allocation(1, b, 1)), backend.rhi);
        assertTrue(pool.valid(scope, a));
        assertTrue(pool.valid(scope, b));
        pool.materialize(scope, plan(allocation(0, b, 1), allocation(1, a, 1)), backend.rhi);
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
                plan(allocation(0, a, 1), allocation(1, a, 1)), backend.rhi));
        assertFalse(pool.hasScope(scope));
        assertEquals(2, retirement.backlog());
        retirement.drainAll();
        assertTrue(backend.created.stream().allMatch(buffer -> buffer.closes == 1));
    }

    @Test
    void foreignBackendCannotReplaceScopeOrRetireItsResources() {
        pool.materialize(scope, plan(allocation(0, a, 1)), backend.rhi);
        var original = pool.resolve(scope, a);
        var other = new Backend();
        assertThrows(IllegalStateException.class, () -> pool.materialize(scope,
                plan(allocation(0, b, 1)), other.rhi));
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
                allocation(1, b, policy("append", false, true))), backend.rhi);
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
        pool.materialize(scope, plan(allocation(0, a, policy("snapshot", false, false))), backend.rhi);
        var original = pool.resolve(scope, a);
        pool.markProduced(scope, a);
        pool.materialize(scope, plan(allocation(0, a, policy("static", true, false))), backend.rhi);
        var immutable = pool.resolve(scope, a);
        assertNotSame(original, immutable);
        assertFalse(pool.valid(scope, a));
        assertEquals(1, retirement.backlog());
        pool.markProduced(scope, a);
        pool.materialize(scope, plan(allocation(0, a, policy("renamed", true, false))), backend.rhi);
        assertSame(immutable, pool.resolve(scope, a));
        assertTrue(pool.valid(scope, a));
        pool.materialize(scope, plan(allocation(0, a, policy("append", false, true))), backend.rhi);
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
        var descriptor = new FrameGraphBufferDescriptor(buffer);
        return new FrameGraphPhysicalPlan.PhysicalAllocationPlan(id, id, key.lifetime(), descriptor,
                List.of(key), descriptor.approximateByteSize());
    }

    /** Exercises the actual storage-buffer creation path without initializing RenderSystem. */
    private static final class Backend {
        final ArrayList<Buffer> created = new ArrayList<>();
        int attempts;
        int failAt = -1;
        final AdvancedShaderBackend shaders = (AdvancedShaderBackend) Proxy.newProxyInstance(
                AdvancedShaderBackend.class.getClassLoader(), new Class<?>[]{AdvancedShaderBackend.class},
                (proxy, method, args) -> {
                    if (!method.getName().equals("createStorageBuffer")) throw new AssertionError(method);
                    if (++attempts == failAt) throw new IllegalStateException("injected allocation failure");
                    var buffer = new Buffer((StorageBufferDescriptor) args[0]);
                    created.add(buffer);
                    return buffer;
                });
        final CombatantRhi rhi = (CombatantRhi) Proxy.newProxyInstance(
                CombatantRhi.class.getClassLoader(), new Class<?>[]{CombatantRhi.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("advancedShaders")) return shaders;
                    throw new AssertionError(method);
                });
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
