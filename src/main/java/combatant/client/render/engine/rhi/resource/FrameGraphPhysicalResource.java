/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.resource;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.framegraph.FrameGraphPhysicalResourceDescriptor;
import combatant.client.render.engine.rhi.shader.RhiStorageBuffer;
import combatant.client.render.engine.rhi.shader.RhiStorageImage;
import combatant.client.render.engine.rhi.shader.RhiStorageVolume;

/**
 * A graph-owned physical allocation shared by the logical resources assigned to it.
 *
 * <p>Accessors expose borrowed backend handles, not independent ownership or a pin.
 * Callers must respect the current graph plan and logical lifetime; an allocation
 * queued for retirement may still report itself open. Only the resource owner may
 * close it after GPU use has ended. This wrapper does not synchronize GPU work.
 */
public final class FrameGraphPhysicalResource implements AutoCloseable {
    private final int allocationId;
    private final FrameGraphPhysicalResourceDescriptor descriptor;
    private final GpuTextureView textureView;
    private final RhiStorageImage storageImage;
    private final RhiStorageBuffer storageBuffer;
    private final RhiStorageVolume storageVolume;
    private final AutoCloseable owned;
    private boolean closed;

    FrameGraphPhysicalResource(int allocationId,
                               FrameGraphPhysicalResourceDescriptor descriptor,
                               GpuTextureView textureView,
                               RhiStorageImage storageImage,
                               RhiStorageBuffer storageBuffer,
                               RhiStorageVolume storageVolume,
                               AutoCloseable owned) {
        this.allocationId = allocationId;
        this.descriptor = descriptor;
        this.textureView = textureView;
        this.storageImage = storageImage;
        this.storageBuffer = storageBuffer;
        this.storageVolume = storageVolume;
        this.owned = owned;
    }

    /**
     * Returns the allocation ID recorded at creation, not a logical resource identity.
     *
     * @return the original physical plan allocation ID; reuse does not update it
     */
    public int allocationId() {
        return allocationId;
    }

    /**
     * Returns the descriptor of the allocation as created, including after closure.
     *
     * @return the original physical descriptor
     */
    public FrameGraphPhysicalResourceDescriptor descriptor() {
        return descriptor;
    }

    /**
     * Returns the borrowed texture view for a texture or storage-image allocation.
     *
     * @return the view owned by this allocation
     * @throws IllegalStateException if closed or no texture view is present
     */
    public GpuTextureView textureView() {
        requireOpen();
        if (textureView == null) throw new IllegalStateException("Physical resource is not a texture");
        return textureView;
    }

    /**
     * Returns the borrowed storage image handle, if provided by the allocation.
     *
     * @return the handle, or {@code null} for other allocation kinds
     * @throws IllegalStateException if this allocation is closed
     */
    public RhiStorageImage storageImage() {
        requireOpen();
        return storageImage;
    }

    /**
     * Returns the borrowed storage buffer handle, if provided by the allocation.
     *
     * @return the handle, or {@code null} for other allocation kinds
     * @throws IllegalStateException if this allocation is closed
     */
    public RhiStorageBuffer storageBuffer() {
        requireOpen();
        return storageBuffer;
    }

    /**
     * Returns the borrowed storage volume handle, if provided by the allocation.
     *
     * @return the handle, or {@code null} for other allocation kinds
     * @throws IllegalStateException if this allocation is closed
     */
    public RhiStorageVolume storageVolume() {
        requireOpen();
        return storageVolume;
    }

    /**
     * Returns whether closure has been initiated, not whether destruction succeeded.
     *
     * @return {@code true} after the first call to {@link #close()} marks the allocation closed
     */
    public boolean isClosed() {
        return closed;
    }

    private void requireOpen() {
        if (closed) throw new IllegalStateException("Frame-graph physical allocation is closed: " + allocationId);
    }

    /**
     * Invalidates all resource accessors and closes the owned backend object once.
     *
     * <p>The caller must ensure GPU use has ended. The closed flag is set before
     * calling the underlying destructor; failure leaves the wrapper closed and
     * subsequent calls do not retry disposal.
     *
     * @throws IllegalStateException if the underlying close throws a checked exception
     */
    @Override
    public void close() {
        if (closed) return;
        closed = true;
        if (owned == null) return;
        try {
            owned.close();
        } catch (RuntimeException | Error t) {
            throw t;
        } catch (Exception t) {
            throw new IllegalStateException("Failed to close frame-graph allocation " + allocationId, t);
        }
    }
}
