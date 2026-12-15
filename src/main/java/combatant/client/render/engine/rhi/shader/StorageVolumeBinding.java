/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Borrowed load/store binding covering one complete XYZ mip of a native 3D image.
 * The volume owns its native image and views; the binding does not retain them or
 * synchronize access. The caller must keep the resource valid through GPU use.
 *
 * @param binding nonnegative index in the pipeline's native resource namespace
 * @param volume live volume created with storage usage
 * @param access shader access within the descriptor's allowed access; null uses that access
 * @param mipLevel zero-based mip index within the volume
 */
public record StorageVolumeBinding(int binding,
                                   RhiStorageVolume volume,
                                   StorageAccess access,
                                   int mipLevel) {
    /**
     * Validates storage usage, liveness, requested access and mip range before publishing
     * the binding. Pipeline slot compatibility and native device affinity are checked separately.
     *
     * @throws IllegalArgumentException if the binding, volume, usage, access or mip is invalid
     * @throws IllegalStateException if the volume is closed
     */
    public StorageVolumeBinding {
        if (binding < 0) throw new IllegalArgumentException("binding");
        if (volume == null) throw new IllegalArgumentException("volume");
        if (volume.isClosed()) throw new IllegalStateException("Storage volume is closed: " + volume.descriptor().label());
        if (!volume.descriptor().storage()) {
            throw new IllegalArgumentException("Storage volume binding requires storage usage: " + volume.descriptor().label());
        }
        access = access == null ? volume.descriptor().access() : access;
        if (!volume.descriptor().access().allows(access)) {
            throw new IllegalArgumentException("Binding access " + access + " exceeds volume access "
                    + volume.descriptor().access() + ": " + volume.descriptor().label());
        }
        if (mipLevel < 0 || mipLevel >= volume.descriptor().mipLevels()) {
            throw new IllegalArgumentException("Storage volume mip out of range: " + mipLevel
                    + " / " + volume.descriptor().mipLevels());
        }
    }

    /**
     * Binds the base mip of a storage-capable volume.
     *
     * @param binding nonnegative native binding index
     * @param volume live volume with storage usage
     * @param access requested access, or null to use the descriptor default
     * @throws IllegalArgumentException if the binding, volume, usage or access is invalid
     * @throws IllegalStateException if the volume is closed
     */
    public StorageVolumeBinding(int binding, RhiStorageVolume volume, StorageAccess access) {
        this(binding, volume, access, 0);
    }

    /**
     * Resolves the selected storage mip at the time of use; the returned view does not own
     * the underlying image and becomes invalid when the volume closes.
     *
     * @return the typed storage view of the selected mip
     * @throws IllegalStateException if the volume has closed since binding construction
     */
    public RhiVolumeView view() {
        return volume.storageView(mipLevel);
    }
}
