/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import combatant.client.render.engine.rhi.RhiGraphicsCommand;
import combatant.client.render.engine.rhi.scissor.NativeDrawScissor;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.ArrayList;

public record PatchDrawCommand(String label,
                               RhiPatchPipeline pipeline,
                               List<GpuTextureView> colorAttachments,
                               @Nullable GpuTextureView depthAttachment,
                               GpuMeshHandle mesh,
                               List<StorageBinding> storageBindings,
                               List<SampledTextureBinding> sampledTextures,
                               List<StorageImageBinding> storageImages,
                               List<SampledVolumeBinding> sampledVolumes,
                               @Nullable RhiStorageBuffer indirectCommands, long indirectOffset,
                               int indirectDrawCount, int indirectStrideBytes,
                               List<NativeUniformBinding> uniformBindings,
                               List<ReadOnlyTableBinding> tableBindings,
                               @Nullable NativeDrawScissor scissor,
                               int instanceCount) implements RhiGraphicsCommand {
    public PatchDrawCommand {
        label = label == null || label.isBlank() ? "combatant-patches" : label;
        if (pipeline == null || colorAttachments == null || colorAttachments.isEmpty()
                || colorAttachments.stream().anyMatch(java.util.Objects::isNull) || mesh == null) {
            throw new IllegalArgumentException("Patch draw requires pipeline, color attachments and mesh");
        }
        colorAttachments = List.copyOf(colorAttachments);
        storageBindings = storageBindings == null || storageBindings.isEmpty() ? List.of() : List.copyOf(storageBindings);
        sampledTextures = sampledTextures == null || sampledTextures.isEmpty() ? List.of() : List.copyOf(sampledTextures);
        storageImages = storageImages == null || storageImages.isEmpty() ? List.of() : List.copyOf(storageImages);
        sampledVolumes = sampledVolumes == null || sampledVolumes.isEmpty() ? List.of() : List.copyOf(sampledVolumes);
        uniformBindings = uniformBindings == null || uniformBindings.isEmpty() ? List.of() : List.copyOf(uniformBindings);
        tableBindings = tableBindings == null || tableBindings.isEmpty() ? List.of() : List.copyOf(tableBindings);
        if (instanceCount < 1 || indirectCommands != null && instanceCount != 1)
            throw new IllegalArgumentException("Invalid direct instance count");
        if (indirectCommands != null && (!indirectCommands.descriptor().indirectSource()
                || indirectOffset < 0 || (indirectOffset & 3) != 0
                || indirectDrawCount < 1 || indirectStrideBytes < 20 || (indirectStrideBytes & 3) != 0
                || (long) (indirectDrawCount - 1) * indirectStrideBytes > Long.MAX_VALUE - indirectOffset
                || indirectOffset + (long) (indirectDrawCount - 1) * indirectStrideBytes
                    > indirectCommands.descriptor().byteSize() - 20L))
            throw new IllegalArgumentException("Invalid indexed-indirect draw range/count/stride");
    }

    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, List<GpuTextureView> colors,
                            @Nullable GpuTextureView depth, GpuMeshHandle mesh,
                            List<StorageBinding> buffers, List<SampledTextureBinding> samplers,
                            List<StorageImageBinding> images, List<SampledVolumeBinding> volumes,
                            @Nullable RhiStorageBuffer indirectCommands, long indirectOffset,
                            int indirectDrawCount, int indirectStrideBytes) {
        this(label, pipeline, colors, depth, mesh, buffers, samplers, images, volumes,
                indirectCommands, indirectOffset, indirectDrawCount, indirectStrideBytes, List.of(), List.of());
    }

    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, List<GpuTextureView> colors,
                            @Nullable GpuTextureView depth, GpuMeshHandle mesh,
                            List<StorageBinding> buffers, List<SampledTextureBinding> samplers,
                            List<StorageImageBinding> images, List<SampledVolumeBinding> volumes,
                            @Nullable RhiStorageBuffer indirectCommands, long indirectOffset,
                            int indirectDrawCount, int indirectStrideBytes,
                            List<NativeUniformBinding> uniforms, List<ReadOnlyTableBinding> tables) {
        this(label, pipeline, colors, depth, mesh, buffers, samplers, images, volumes,
                indirectCommands, indirectOffset, indirectDrawCount, indirectStrideBytes,
                uniforms, tables, null, 1);
    }

    /** Ordered direct composition currently admits only color-only, shader-read-only triangle draws. */
    public void requireOrderedDirect() {
        if (!(pipeline instanceof RhiMeshPipeline) || pipeline.controlPoints() != 0
                || indirectCommands != null || colorAttachments.size() != 1 || depthAttachment != null
                || !storageImages.isEmpty() || !sampledVolumes.isEmpty()) {
            throw new IllegalArgumentException("Ordered native draw requires a direct color-only mesh: " + label);
        }
        for (ShaderResourceSlot slot : pipeline.resources().slots()) {
            if (slot.kind() != ShaderResourceKind.SAMPLED_TEXTURE
                    && slot.kind() != ShaderResourceKind.UNIFORM_BUFFER
                    && (slot.kind() != ShaderResourceKind.STORAGE_BUFFER || slot.access().writable())) {
                throw new IllegalArgumentException("Unsupported ordered native resource: " + slot);
            }
        }
        for (StorageBinding binding : storageBindings) {
            if (binding.access().writable()) throw new IllegalArgumentException("Ordered draw storage must be read-only");
        }
        var target = colorAttachments.getFirst().texture();
        for (SampledTextureBinding binding : sampledTextures) {
            if (binding.texture().texture() == target)
                throw new IllegalArgumentException("Ordered native draw cannot sample its color attachment");
        }
    }

    /** Resolves frame leases immediately before submission; null means no additional bindings. */
    public @Nullable ResolvedTables resolveTables(AdvancedShaderBackend backend) {
        if (tableBindings.isEmpty()) return null;
        ArrayList<StorageBinding> buffers = null;
        ArrayList<SampledTextureBinding> sampled = null;
        for (ReadOnlyTableBinding binding : tableBindings) {
            var slice = binding.slice();
            slice.requireBackend(backend);
            switch (slice.transport()) {
                case STORAGE_BUFFER -> {
                    if (buffers == null) buffers = new ArrayList<>(storageBindings);
                    buffers.add(slice.storageBinding(binding.binding()));
                }
                case SAMPLED_TEXTURE -> {
                    if (sampled == null) sampled = new ArrayList<>(sampledTextures);
                    sampled.add(slice.sampledBinding(binding.binding()));
                }
            }
        }
        return new ResolvedTables(buffers != null ? List.copyOf(buffers) : storageBindings,
                sampled != null ? List.copyOf(sampled) : sampledTextures);
    }

    public record ResolvedTables(List<StorageBinding> storage, List<SampledTextureBinding> sampled) {}

    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, List<GpuTextureView> colors,
                            @Nullable GpuTextureView depth, GpuMeshHandle mesh,
                            List<StorageBinding> buffers, List<SampledTextureBinding> samplers,
                            List<StorageImageBinding> images, List<SampledVolumeBinding> volumes,
                            @Nullable RhiStorageBuffer indirectCommands, long indirectOffset) {
        this(label, pipeline, colors, depth, mesh, buffers, samplers, images, volumes,
                indirectCommands, indirectOffset, 1, 20);
    }

    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, List<GpuTextureView> colors,
                            @Nullable GpuTextureView depth, GpuMeshHandle mesh,
                            List<StorageBinding> buffers, List<SampledTextureBinding> samplers,
                            List<StorageImageBinding> images, List<SampledVolumeBinding> volumes) {
        this(label, pipeline, colors, depth, mesh, buffers, samplers, images, volumes, null, 0L, 1, 20);
    }

    public PatchDrawCommand(String label,
                            RhiPatchPipeline pipeline,
                            List<GpuTextureView> colorAttachments,
                            @Nullable GpuTextureView depthAttachment,
                            GpuMeshHandle mesh,
                            List<StorageBinding> storageBindings,
                            List<SampledTextureBinding> sampledTextures,
                            List<StorageImageBinding> storageImages) {
        this(label, pipeline, colorAttachments, depthAttachment, mesh,
                storageBindings, sampledTextures, storageImages, List.of());
    }

    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, GpuTextureView colorAttachment,
                            @Nullable GpuTextureView depthAttachment, GpuMeshHandle mesh,
                            List<StorageBinding> storageBindings, List<SampledTextureBinding> sampledTextures,
                            List<StorageImageBinding> storageImages) {
        this(label, pipeline, List.of(colorAttachment), depthAttachment, mesh,
                storageBindings, sampledTextures, storageImages, List.of());
    }

    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, GpuTextureView colorAttachment,
                            @Nullable GpuTextureView depthAttachment, GpuMeshHandle mesh,
                            List<StorageBinding> storageBindings) {
        this(label, pipeline, List.of(colorAttachment), depthAttachment, mesh,
                storageBindings, List.of(), List.of(), List.of());
    }

    public GpuTextureView colorAttachment() {
        if (colorAttachments.size() != 1) {
            throw new IllegalStateException("Patch draw has " + colorAttachments.size() + " color attachments");
        }
        return colorAttachments.get(0);
    }
}
