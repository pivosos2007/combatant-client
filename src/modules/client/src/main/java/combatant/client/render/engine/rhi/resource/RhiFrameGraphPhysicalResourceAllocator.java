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
import combatant.client.render.engine.framegraph.FrameGraphPhysicalResourceDescriptor;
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

import java.util.Objects;

/**
 * Allocates graph-owned GPU objects for one active backend lifetime.
 * The pool supplies allocation identity, descriptor, label and retirement queue; this adapter
 * only lowers the descriptor to RenderPearl/RHI creation calls and preserves partial-failure
 * ownership through the supplied queue. It performs no reuse or planning decisions.
 */
public final class RhiFrameGraphPhysicalResourceAllocator implements FrameGraphPhysicalResourceAllocator {
    private final CombatantRhi rhi;

    public RhiFrameGraphPhysicalResourceAllocator(CombatantRhi rhi) {
        this.rhi = Objects.requireNonNull(rhi, "rhi");
    }

    @Override
    public FrameGraphPhysicalResource allocate(int allocationId,
                                               FrameGraphPhysicalResourceDescriptor descriptor,
                                               String label,
                                               FrameResourceRetirementQueue retirementQueue) {
        if (descriptor instanceof FrameGraphTextureDescriptor texture) {
            if (texture.storage()) {
                RhiStorageImage image = rhi.advancedShaders().createStorageImage(new StorageImageDescriptor(
                        label, texture.width(), texture.height(), texture.format(), texture.storageAccess(),
                        texture.sampled(), texture.renderAttachment(), texture.mipLevels()));
                try {
                    return new FrameGraphPhysicalResource(allocationId, descriptor,
                            image.view(), image, null, null, image);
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
                return new FrameGraphPhysicalResource(allocationId, descriptor,
                        view, null, null, null, owned);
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
            return new FrameGraphPhysicalResource(allocationId, descriptor,
                    null, null, null, created, created);
        }
        if (descriptor instanceof FrameGraphBufferDescriptor bufferDescriptor) {
            StorageBufferDescriptor buffer = bufferDescriptor.buffer();
            RhiStorageBuffer created = rhi.advancedShaders().createStorageBuffer(new StorageBufferDescriptor(
                    label, buffer.elementLayout(), buffer.elementCapacity(), buffer.access(),
                    buffer.indirectSource(), buffer.gpuOwned(), buffer.staticUpload(), buffer.appendOnly()));
            return new FrameGraphPhysicalResource(allocationId, descriptor,
                    null, null, created, null, created);
        }
        throw new IllegalArgumentException("Unsupported frame-graph physical descriptor: " + descriptor.getClass().getName());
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
