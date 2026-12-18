/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Owned native 3D image allocated by an RHI backend. Logical XYZ dimensions and
 * mip indices are backend independent. Views and transfer selectors borrow this
 * resource; they do not extend its lifetime. The owner is responsible for
 * synchronization and eventual close on the appropriate backend execution path.
 * Logical close invalidates selectors even if native destruction is deferred.
 */
public interface RhiStorageVolume extends AutoCloseable {
    /**
     * @return the allocation descriptor; this is metadata, not a native capability query
     */
    StorageVolumeDescriptor descriptor();

    /**
     * @return whether logical close has occurred, not whether native destruction has completed
     */
    boolean isClosed();

    /**
     * @return diagnostic backend name; not a device identity or capability token
     */
    String backendName();

    /**
     * Returns diagnostic metadata without acquiring a native view or waiting for the GPU.
     *
     * @return descriptor dimensions, format, usage, estimated size and current closed state
     */
    default RhiVolumeDebugInfo debugInfo() {
        StorageVolumeDescriptor descriptor = descriptor();
        return new RhiVolumeDebugInfo(backendName(), descriptor.label(),
                descriptor.width(), descriptor.height(), descriptor.depth(), descriptor.mipLevels(),
                descriptor.format(), descriptor.usage(), descriptor.approximateByteSize(), isClosed());
    }

    /**
     * Creates a logical view without allocating its native handle.
     *
     * @param descriptor requested mip range and shader usages
     * @return a non-owning view of this volume
     * @throws IllegalArgumentException if the descriptor, range or usage is invalid
     * @throws IllegalStateException if this volume is closed
     */
    default RhiVolumeView view(VolumeViewDescriptor descriptor) {
        return new RhiVolumeView(this, descriptor);
    }

    /**
     * @param mipLevel zero-based mip for image load/store
     * @return a borrowed storage view covering the complete mip
     * @throws IllegalArgumentException if storage usage is absent or the level is invalid
     * @throws IllegalStateException if this volume is closed
     */
    default RhiVolumeView storageView(int mipLevel) {
        return view(VolumeViewDescriptor.storage(mipLevel));
    }

    /**
     * Selects transfer subresources independently of shader usage.
     *
     * @param baseMipLevel zero-based first mip
     * @param mipLevels positive number of consecutive levels
     * @return a borrowed range selector
     * @throws IllegalArgumentException if the range is invalid
     * @throws IllegalStateException if this volume is closed
     */
    default RhiVolumeSubresource subresources(int baseMipLevel, int mipLevels) {
        return new RhiVolumeSubresource(this, baseMipLevel, mipLevels);
    }

    /**
     * @param mipLevel zero-based mip in this image
     * @return a borrowed single-mip transfer selector
     * @throws IllegalArgumentException if the level is invalid
     * @throws IllegalStateException if this volume is closed
     */
    default RhiVolumeSubresource mip(int mipLevel) {
        return RhiVolumeSubresource.mip(this, mipLevel);
    }

    /**
     * @return a borrowed sampled view of the entire mip chain
     * @throws IllegalArgumentException if sampled usage is absent
     * @throws IllegalStateException if this volume is closed
     */
    default RhiVolumeView sampledView() {
        return view(VolumeViewDescriptor.sampled(0, descriptor().mipLevels()));
    }

    /**
     * @param mipLevel zero-based level for sampling
     * @return a borrowed sampled view of that single mip
     * @throws IllegalArgumentException if sampled usage is absent or the level is invalid
     * @throws IllegalStateException if this volume is closed
     */
    default RhiVolumeView sampledMipView(int mipLevel) {
        return view(VolumeViewDescriptor.sampledMip(mipLevel));
    }

    /**
     * Invalidates logical views and releases the owned native resources according to
     * the backend lifetime policy. GL deletes texture handles; Vulkan queues destruction
     * through the encoder. This call does not promise GPU completion or retry after
     * a native destruction failure.
     */
    @Override
    void close();
}
