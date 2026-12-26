/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.asset.model.gpu;

import combatant.client.render.engine.asset.model.ImportedModelRepository;
import combatant.client.render.engine.asset.model.ModelRuntimeAsset;
import combatant.client.render.engine.resource.BoundedResidencyCache;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.util.resources.asset.AssetLoad;
import combatant.client.util.resources.asset.AssetLoadPhase;

/**
 * Shared residency cache for imported immutable model geometry.
 *
 * <p>Cache identity is the immutable CPU runtime asset object. Resource reload creates a new CPU
 * epoch and invalidates all physical residency. Backend changes are keyed by RHI object identity so
 * GL/Vulkan handles can never cross the backend boundary. Retention is bounded per asset entry;
 * capacity eviction and reload both retire physical residency through the owning backend queue.</p>
 */
public final class ModelGpuResidencyManager {
    public static final int DEFAULT_MAX_ENTRIES = 256;
    private static final ModelGpuResidencyManager GLOBAL = new ModelGpuResidencyManager();

    private final BoundedResidencyCache<ModelRuntimeAsset, ModelGpuAssetResidency> cache;
    private CombatantRhi owner;
    private long sourceEpoch = Long.MIN_VALUE;
    private long uploads;
    private long cacheHits;
    private long invalidations;

    public ModelGpuResidencyManager() {
        this(DEFAULT_MAX_ENTRIES);
    }

    ModelGpuResidencyManager(int maxEntries) {
        this.cache = new BoundedResidencyCache<>(maxEntries);
    }

    public static ModelGpuResidencyManager global() { return GLOBAL; }

    public synchronized ModelGpuAssetResidency acquire(CombatantRhi rhi, ModelRuntimeAsset asset) {
        if (rhi == null) throw new IllegalArgumentException("RHI is required");
        if (asset == null) throw new IllegalArgumentException("Imported model runtime asset is required");
        long currentEpoch = ImportedModelRepository.global().epoch();
        if (asset.sourceEpoch() > 0L && asset.sourceEpoch() != currentEpoch) {
            throw new IllegalStateException("Stale imported asset cannot acquire GPU residency after resource reload: "
                    + asset.asset().id() + " assetEpoch=" + asset.sourceEpoch() + " currentEpoch=" + currentEpoch);
        }
        if (owner != rhi) {
            invalidateImmediate();
            owner = rhi;
            sourceEpoch = currentEpoch;
        } else if (sourceEpoch != currentEpoch) {
            retireCached();
            sourceEpoch = currentEpoch;
        }
        BoundedResidencyCache.Stats before = cache.stats();
        ModelGpuAssetResidency residency = cache.acquire(
                asset,
                key -> ModelGpuAssetResidency.upload(rhi, key),
                this::retire,
                value -> !value.isClosed()
        );
        if (residency == null) throw new IllegalStateException("Imported model GPU upload returned null");
        BoundedResidencyCache.Stats after = cache.stats();
        uploads += after.creations() - before.creations();
        cacheHits += after.hits() - before.hits();
        long evicted = after.evictions() - before.evictions();
        if (evicted > 0) invalidations += evicted;
        return residency;
    }

    public synchronized void release(ModelRuntimeAsset asset) {
        if (asset == null) return;
        cache.remove(asset, this::retire);
    }

    /** Called before an RHI owner is destroyed/switched. */
    public synchronized void releaseBackend(CombatantRhi rhi) {
        if (owner != rhi) return;
        invalidateImmediate();
        owner = null;
        sourceEpoch = Long.MIN_VALUE;
    }

    public synchronized void invalidateAll() {
        retireCached();
        sourceEpoch = ImportedModelRepository.global().epoch();
    }

    public synchronized ModelGpuResidencyStats statsSnapshot() {
        int primitiveCount = 0;
        int textureVariants = 0;
        long textureBytes = 0L;
        for (ModelGpuAssetResidency residency : cache.values()) {
            if (!residency.isClosed()) {
                primitiveCount += residency.primitiveCount();
                textureVariants += residency.textureVariantCount();
                textureBytes += residency.textureGpuBytesEstimate();
            }
        }
        return new ModelGpuResidencyStats(cache.size(), primitiveCount, textureVariants, textureBytes,
                uploads, cacheHits, invalidations);
    }

    private void retireCached() {
        if (cache.size() == 0) return;
        invalidations++;
        cache.clear(this::retire);
    }

    private void invalidateImmediate() {
        if (cache.size() == 0) return;
        invalidations++;
        cache.clear(ModelGpuResidencyManager::closeImmediate);
    }

    private void retire(ModelGpuAssetResidency residency) {
        if (residency == null || residency.isClosed()) return;
        CombatantRhi currentOwner = owner;
        if (currentOwner == null) {
            residency.close();
            return;
        }
        currentOwner.resources().retire(residency);
    }

    private static void closeImmediate(ModelGpuAssetResidency residency) {
        if (residency == null || residency.isClosed()) return;
        try {
            residency.close();
        } catch (Throwable ignored) { }
    }

    @AssetLoad(value = {AssetLoadPhase.INITIALIZE, AssetLoadPhase.RELOAD}, order = 60)
    public static void invalidateImportedGpuResidency() {
        GLOBAL.invalidateAll();
    }
}
