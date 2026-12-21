/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.resource;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.framegraph.FrameGraphBufferDescriptor;
import combatant.client.render.engine.framegraph.FrameGraphPhysicalPlan;
import combatant.client.render.engine.framegraph.FrameGraphPhysicalResourceDescriptor;
import combatant.client.render.engine.framegraph.FrameGraphResourceKey;
import combatant.client.render.engine.framegraph.FrameGraphResourceLifetime;
import combatant.client.render.engine.framegraph.FrameGraphTextureDescriptor;
import combatant.client.render.engine.framegraph.FrameGraphVolumeDescriptor;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.RhiStorageVolume;
import combatant.client.render.engine.rhi.shader.RhiTextureUsage;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;
import combatant.client.render.engine.rhi.shader.StorageImageDescriptor;
import combatant.client.render.engine.rhi.shader.StorageVolumeDescriptor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Owns physical allocations for compiled frame graphs, partitioned by scope-token identity.
 *
 * <p>Persistent entries are reused by logical key, transient entries by allocation ID,
 * subject to descriptor compatibility. Multiple logical keys may resolve to the same
 * allocation. Unlike the frame-target pools, transient allocations stay installed across
 * frame boundaries when the plan remains compatible; beginning a frame only clears their
 * logical production flags. Reuse requires externally ordered GPU access, not a per-allocation
 * completion test. The compiled graph controls alias lifetimes and barrier placement.
 * Removed allocations are transferred to the shared retirement queue.
 *
 * <p>Use from the owning render thread; only materialization checks the thread explicitly.
 * Synchronization of the maps does not grant cross-thread GPU access or protect handles
 * after they are returned. The supplied RHI and current RenderSystem device must refer
 * to the same backend lifetime; scope ownership compares the RHI object identity, not
 * native device generation.
 */
public final class FrameGraphPhysicalResourcePool implements AutoCloseable {
    private final FrameResourceRetirementQueue retirementQueue;
    private final Runnable assertRenderThread;
    private final IdentityHashMap<Object, Scope> scopes = new IdentityHashMap<>();

    FrameGraphPhysicalResourcePool(FrameResourceRetirementQueue retirementQueue) {
        this(retirementQueue, RenderSystem::assertOnRenderThread);
    }

    /** Supplies the thread check separately so allocation failure can be exercised without a GPU device. */
    FrameGraphPhysicalResourcePool(FrameResourceRetirementQueue retirementQueue, Runnable assertRenderThread) {
        this.retirementQueue = Objects.requireNonNull(retirementQueue, "retirementQueue");
        this.assertRenderThread = Objects.requireNonNull(assertRenderThread, "assertRenderThread");
    }

    /**
     * Installs the physical allocations and logical bindings for a compiled plan.
     *
     * <p>Stages compatible entries and newly created allocations before publishing
     * the scope. If staging fails, the previous bindings and validity are unchanged;
     * the successfully recorded unpublished allocations are queued for retirement. This
     * recovery assumes retirement enqueue succeeds. After staging succeeds the new scope
     * is published before superseded entries are retired; a failure in that retirement
     * phase does not roll back publication.
     *
     * <p>A logical key retains its validity only if it still resolves to the same physical
     * entry. This is a bookkeeping rule, not validation of the new alias intervals or
     * contents. Persistent allocations use the first logical key in their allocation
     * plan; the compiler must provide the intended one-key persistent mapping and
     * nonoverlapping transient alias intervals. Release a scope on its owning backend
     * before using another RHI identity.
     *
     * @param scopeToken non-null graph identity, compared by reference
     * @param plan the non-null compiled physical plan
     * @param rhi the non-null active backend
     * @throws IllegalArgumentException if an argument is null, an allocation descriptor is
     *         unsupported, or the plan contains duplicate allocation IDs or logical keys
     * @throws IllegalStateException if the scope belongs to another RHI or allocation fails with that exception
     */
    public synchronized void materialize(Object scopeToken, FrameGraphPhysicalPlan plan, CombatantRhi rhi) {
        if (scopeToken == null) throw new IllegalArgumentException("scopeToken");
        if (plan == null) throw new IllegalArgumentException("plan");
        if (rhi == null) throw new IllegalArgumentException("rhi");
        assertRenderThread.run();
        Scope previous = scopes.get(scopeToken);
        if (previous != null && previous.owner != rhi) {
            throw new IllegalStateException("Frame-graph scope belongs to another RHI");
        }
        Scope next = new Scope();
        next.owner = rhi;
        next.plan = plan;
        HashSet<Entry> retained = new HashSet<>();
        HashSet<Integer> allocationIds = new HashSet<>();
        // Pre-size before creating resources so recording ownership does not grow the list.
        ArrayList<Entry> created = new ArrayList<>(plan.physicalAllocations().size());

        try {
            for (FrameGraphPhysicalPlan.PhysicalAllocationPlan allocation : plan.physicalAllocations()) {
                if (!allocationIds.add(allocation.allocationId())) {
                    throw new IllegalArgumentException("Duplicate physical allocation ID: " + allocation.allocationId());
                }
                Entry entry;
                if (allocation.lifetime() == FrameGraphResourceLifetime.PERSISTENT) {
                    FrameGraphResourceKey logical = allocation.logicalResources().getFirst();
                    entry = previous == null ? null : previous.persistent.get(logical);
                    if (!compatible(entry, allocation.descriptor())) {
                        entry = create(allocation, rhi);
                        created.add(entry);
                    }
                    next.persistent.put(logical, entry);
                } else {
                    entry = previous == null ? null : previous.transientAllocations.get(allocation.allocationId());
                    if (!compatible(entry, allocation.descriptor())) {
                        entry = create(allocation, rhi);
                        created.add(entry);
                    }
                    next.transientAllocations.put(allocation.allocationId(), entry);
                }
                retained.add(entry);
                for (FrameGraphResourceKey logical : allocation.logicalResources()) {
                    if (next.logical.putIfAbsent(logical, entry) != null) {
                        throw new IllegalArgumentException("Duplicate logical resource binding: " + logical.name());
                    }
                    if (previous != null && previous.logical.get(logical) == entry && previous.valid.contains(logical)) {
                        next.valid.add(logical);
                    }
                }
            }
        } catch (RuntimeException | Error failure) {
            // Allocation may have recorded initialization work. Use the owning backend's
            // retirement queue rather than assuming unpublished handles can be destroyed immediately.
            for (Entry entry : created) retire(entry);
            throw failure;
        }

        scopes.put(scopeToken, next);
        if (previous != null) {
            retireMissing(previous.transientAllocations.values(), retained);
            retireMissing(previous.persistent.values(), retained);
        }
    }

    /**
     * Tests whether a successfully materialized scope is currently registered.
     * A failed replacement leaves the previously installed scope registered.
     *
     * @param scopeToken graph identity, or {@code null}
     * @return whether the token is present in the scope map
     */
    public synchronized boolean hasScope(Object scopeToken) {
        return scopeToken != null && scopes.containsKey(scopeToken);
    }

    /**
     * Resolves a logical key against the installed physical bindings.
     *
     * <p>Does not test content validity. The returned allocation is borrowed and
     * may alias other logical keys; do not retain it across scope release or plan replacement.
     *
     * @param scopeToken graph identity
     * @param logical resource key
     * @return the bound allocation, or {@code null} if either lookup fails; its allocation
     *         ID and descriptor reflect creation, not necessarily the current plan's ID or label
     */
    public synchronized FrameGraphPhysicalResource resolve(Object scopeToken, FrameGraphResourceKey logical) {
        Scope scope = scopes.get(scopeToken);
        if (scope == null || logical == null) return null;
        Entry entry = scope.logical.get(logical);
        return entry == null ? null : entry.resource;
    }

    /**
     * Tests the recorded production state of a logical key.
     *
     * @param scopeToken graph identity
     * @param logical resource key
     * @return whether the scope records the key as valid; not a GPU fence, liveness or alias
     *         hazard check. Alias invalidation is performed by the graph executor.
     */
    public synchronized boolean valid(Object scopeToken, FrameGraphResourceKey logical) {
        Scope scope = scopes.get(scopeToken);
        return scope != null && scope.valid.contains(logical);
    }

    /**
     * Records a logical resource as produced without submitting work or waiting for it.
     * The graph executor calls this after a pass callback returns for its declared non-external
     * writes. This operation does not inspect attachments, establish a barrier or invalidate
     * other logical keys sharing the allocation. An absent scope or null key is ignored.
     * External keys need no physical binding, although normal graph execution does not
     * mark their writes through this method.
     *
     * @param scopeToken graph identity
     * @param logical resource produced by the caller
     * @throws IllegalStateException if a non-external key has no physical binding in the scope
     */
    public synchronized void markProduced(Object scopeToken, FrameGraphResourceKey logical) {
        Scope scope = scopes.get(scopeToken);
        if (scope == null || logical == null) return;
        if (logical.lifetime() != FrameGraphResourceLifetime.EXTERNAL && !scope.logical.containsKey(logical)) {
            throw new IllegalStateException("Logical resource has no materialized physical allocation: " + logical.name());
        }
        scope.valid.add(logical);
    }

    /**
     * Clears the production flag of one logical key without retiring its allocation
     * or clearing other keys that alias it. Missing scopes and null keys are ignored.
     *
     * @param scopeToken graph identity
     * @param logical resource whose contents should no longer be considered valid
     */
    public synchronized void invalidateLogical(Object scopeToken, FrameGraphResourceKey logical) {
        Scope scope = scopes.get(scopeToken);
        if (scope != null && logical != null) scope.valid.remove(logical);
    }

    /**
     * Clears transient production flags in all registered scopes without releasing allocations.
     * Persistent and external flags are not cleared by this method.
     * This is a logical frame boundary, not a wait for prior-frame GPU work.
     */
    public synchronized void beginFrame() {
        for (Scope scope : scopes.values()) {
            scope.valid.removeIf(resource -> resource.lifetime() == FrameGraphResourceLifetime.TRANSIENT);
        }
    }

    /**
     * Removes all registered scopes and queues their distinct physical allocations
     * for retirement. All logical bindings and recorded validity are discarded.
     * Does not wait for GPU completion or close the retirement queue. The owner must stop
     * recording uses of removed allocations and seal retirement behind their last GPU use.
     */
    public synchronized void invalidateAll() {
        for (Scope scope : scopes.values()) retireAll(scope);
        scopes.clear();
    }

    /**
     * Removes a graph scope and retires its allocations once per distinct entry.
     * The scope is removed before retirement is enqueued; if enqueueing fails, another
     * release by the same token cannot recover the removed scope. Previously borrowed
     * handles cease to be usable through the graph even if native destruction has not occurred.
     *
     * @param scopeToken graph identity; an unregistered token has no effect
     */
    public synchronized void releaseScope(Object scopeToken) {
        Scope scope = scopes.remove(scopeToken);
        if (scope != null) retireAll(scope);
    }

    /**
     * Invalidates all scopes through the shared retirement queue.
     * Does not mark this pool permanently closed or drain the queue.
     */
    @Override
    public synchronized void close() {
        invalidateAll();
    }

    /**
     * Creates one owned allocation using the selected descriptor kind. Ordinary
     * textures obtain a view from the current RenderSystem device; storage resources
     * are created through the supplied RHI, preserving the buffer upload policy.
     * Both must refer to the same backend. Descriptor compatibility is not a device
     * feature or native sample-count check.
     * No initial logical content validity is established here.
     */
    private Entry create(FrameGraphPhysicalPlan.PhysicalAllocationPlan allocation, CombatantRhi rhi) {
        String label = "combatant-framegraph-" + allocation.allocationId() + "-"
                + allocation.logicalResources().getFirst().name().replace('.', '-');
        FrameGraphPhysicalResourceDescriptor descriptor = allocation.descriptor();
        if (descriptor instanceof FrameGraphTextureDescriptor texture) {
            if (texture.storage()) {
                RhiStorageImage image = rhi.advancedShaders().createStorageImage(new StorageImageDescriptor(
                        label, texture.width(), texture.height(), texture.format(), texture.storageAccess(),
                        texture.sampled(), texture.renderAttachment(), texture.mipLevels()));
                try {
                    return new Entry(new FrameGraphPhysicalResource(allocation.allocationId(), descriptor,
                            image.view(), image, null, null, image));
                } catch (RuntimeException | Error failure) {
                    retirementQueue.retire(image);
                    throw failure;
                }
            }
            int nativeUsage = texture.usage() & ~RhiTextureUsage.STORAGE_IMAGE;
            GpuTexture gpuTexture = texture.samples() > 1
                    ? rhi.msaa().createTexture(label, nativeUsage, texture.format(), texture.width(), texture.height(), texture.samples())
                    : RenderSystem.getDevice().createTexture(label, nativeUsage, texture.format(),
                            texture.width(), texture.height(), 1, texture.mipLevels());
            GpuTextureView view = null;
            try {
                view = RenderSystem.getDevice().createTextureView(gpuTexture);
                OwnedTexture owned = new OwnedTexture(gpuTexture, view);
                return new Entry(new FrameGraphPhysicalResource(allocation.allocationId(), descriptor,
                        view, null, null, null, owned));
            } catch (RuntimeException | Error t) {
                // Keep both handles owned until queued initialization work has completed.
                retirementQueue.retire(new OwnedTexture(gpuTexture, view));
                throw t;
            }
        }
        if (descriptor instanceof FrameGraphVolumeDescriptor volumeDescriptor) {
            StorageVolumeDescriptor volume = volumeDescriptor.volume();
            RhiStorageVolume created = rhi.advancedShaders().createStorageVolume(new StorageVolumeDescriptor(
                    label, volume.width(), volume.height(), volume.depth(), volume.format(), volume.access(),
                    volume.usage(), volume.mipLevels()));
            return new Entry(new FrameGraphPhysicalResource(allocation.allocationId(), descriptor,
                    null, null, null, created, created));
        }
        if (descriptor instanceof FrameGraphBufferDescriptor bufferDescriptor) {
            StorageBufferDescriptor buffer = bufferDescriptor.buffer();
            RhiStorageBuffer created = rhi.advancedShaders().createStorageBuffer(new StorageBufferDescriptor(
                    label, buffer.elementLayout(), buffer.elementCapacity(), buffer.access(),
                    buffer.indirectSource(), buffer.gpuOwned(), buffer.staticUpload(), buffer.appendOnly()));
            return new Entry(new FrameGraphPhysicalResource(allocation.allocationId(), descriptor,
                    null, null, created, null, created));
        }
        throw new IllegalArgumentException("Unsupported frame-graph physical descriptor: " + descriptor.getClass().getName());
    }

    /**
     * Tests reuse against the allocation's original descriptor and closed flag;
     * this does not validate logical contents.
     */
    private static boolean compatible(Entry entry, FrameGraphPhysicalResourceDescriptor descriptor) {
        return entry != null && !entry.resource.isClosed() && entry.resource.descriptor().aliasCompatible(descriptor);
    }

    /**
     * Queues previous entries that are absent from the retained set.
     */
    private void retireMissing(Iterable<Entry> oldEntries, Set<Entry> retained) {
        for (Entry entry : oldEntries) if (entry != null && !retained.contains(entry)) retire(entry);
    }

    private void retire(Entry entry) {
        if (entry != null && !entry.resource.isClosed()) retirementQueue.retire(entry.resource);
    }

    /**
     * Deduplicates aliased entries before retirement and removes all bindings,
     * validity flags, plan and owner from the scope.
     */
    private void retireAll(Scope scope) {
        HashSet<Entry> unique = new HashSet<>();
        unique.addAll(scope.transientAllocations.values());
        unique.addAll(scope.persistent.values());
        for (Entry entry : unique) retire(entry);
        scope.transientAllocations.clear();
        scope.persistent.clear();
        scope.logical.clear();
        scope.valid.clear();
        scope.plan = FrameGraphPhysicalPlan.EMPTY;
        scope.owner = null;
    }

    /**
     * Maps physical ownership and per-logical-key validity for one graph identity.
     */
    private static final class Scope {
        CombatantRhi owner;
        FrameGraphPhysicalPlan plan = FrameGraphPhysicalPlan.EMPTY;
        Map<Integer, Entry> transientAllocations = new HashMap<>();
        Map<FrameGraphResourceKey, Entry> persistent = new HashMap<>();
        Map<FrameGraphResourceKey, Entry> logical = new HashMap<>();
        final Set<FrameGraphResourceKey> valid = new HashSet<>();
    }

    /** Owns one physical resource; all keys bound to this entry share its lifetime. */
    private record Entry(FrameGraphPhysicalResource resource) {
    }

    /**
     * Owns an ordinary texture and its optional view. Attempts both closes in view-first
     * order, preserving both distinct failures and giving an {@link Error} precedence.
     */
    private record OwnedTexture(GpuTexture texture, GpuTextureView view) implements AutoCloseable {
        @Override
        public void close() {
            if (view != null) {
                try {
                    view.close();
                } catch (RuntimeException | Error failure) {
                    try {
                        texture.close();
                    } catch (RuntimeException | Error closeFailure) {
                        if (closeFailure instanceof Error && !(failure instanceof Error)) {
                            closeFailure.addSuppressed(failure);
                            throw closeFailure;
                        }
                        if (failure != closeFailure) failure.addSuppressed(closeFailure);
                    }
                    throw failure;
                }
            }
            texture.close();
        }
    }
}
