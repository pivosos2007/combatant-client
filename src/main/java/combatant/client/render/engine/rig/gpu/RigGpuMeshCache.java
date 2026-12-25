/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rig.gpu;

import combatant.client.render.engine.resource.BoundedResidencyCache;
import combatant.client.render.engine.rhi.CombatantRhi;
import combatant.client.render.engine.rhi.upload.PersistentGpuMesh;
import combatant.client.render.engine.rig.mesh.RigMeshCompiler;
import combatant.client.render.engine.rig.mesh.RigMeshData;
import combatant.client.util.resources.asset.AssetLoad;
import combatant.client.util.resources.asset.AssetLoadPhase;

/**
 * Shared GPU residency for immutable skinned model geometry. The vertex/index stream is uploaded
 * once per rig mesh and RHI owner, not recreated from its triangles on every frame. Unlike the
 * render-state palette, meshes are independent of the actor pose and safe to reuse for instances.
 * Retention is bounded by an identity-keyed LRU so inactive model variants are retired through
 * the backend frame queue instead of growing GPU memory indefinitely.
 * All operations are render-thread confined (as is the underlying Mojang device).
 */
public final class RigGpuMeshCache {
    public static final int DEFAULT_MAX_ENTRIES = 256;
    private static final RigGpuMeshCache GLOBAL = new RigGpuMeshCache();
    private final BoundedResidencyCache<RigMeshData, PersistentGpuMesh> resident;
    private CombatantRhi owner;

    public static RigGpuMeshCache global() { return GLOBAL; }

    public RigGpuMeshCache() {
        this(DEFAULT_MAX_ENTRIES);
    }

    RigGpuMeshCache(int maxEntries) {
        this.resident = new BoundedResidencyCache<>(maxEntries);
    }

    public synchronized PersistentGpuMesh acquire(CombatantRhi rhi, RigMeshData mesh) {
        if (rhi == null || mesh == null) throw new IllegalArgumentException("RHI and mesh required");
        if (owner != rhi) {
            // The previous backend owns its physical buffers and destroys them on shutdown.
            // Retire handles through that backend if still alive.
            retireAll();
            owner = rhi;
        }
        PersistentGpuMesh allocation = resident.acquire(
                mesh,
                key -> upload(rhi, key),
                this::retireOne,
                value -> !value.isClosed()
        );
        if (allocation == null) throw new IllegalStateException("Persistent rig mesh upload returned null");
        return allocation;
    }

    public synchronized BoundedResidencyCache.Stats statsSnapshot() {
        return resident.stats();
    }

    /** Must run at the texture/model resource epoch boundary. */
    public synchronized void invalidate() {
        retireAll();
    }

    public synchronized void releaseBackend(CombatantRhi rhi) {
        if (owner != rhi) return;
        retireAll();
        owner = null;
    }

    private static PersistentGpuMesh upload(CombatantRhi rhi, RigMeshData mesh) {
        try (var compiled = RigMeshCompiler.compile(mesh)) {
            return rhi.persistentMeshes().upload("Combatant persistent skinned rig", compiled);
        }
    }

    private void retireOne(PersistentGpuMesh mesh) {
        if (mesh == null || mesh.isClosed()) return;
        if (owner != null) owner.resources().retire(mesh);
        else mesh.close();
    }

    private void retireAll() {
        resident.clear(this::retireOne);
    }

    @AssetLoad(value = {AssetLoadPhase.INITIALIZE, AssetLoadPhase.RELOAD}, order = 70)
    public static void invalidateRigMeshes() { GLOBAL.invalidate(); }
}
