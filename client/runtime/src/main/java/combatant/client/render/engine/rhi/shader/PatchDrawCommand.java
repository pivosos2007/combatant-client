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

/**
 * Describes a native indexed graphics draw, using triangle or patch topology from the
 * pipeline. The command borrows the mesh, attachment views, pipeline and bound resources;
 * it snapshots the binding lists but does not retain native handles or frame table leases.
 * It neither submits GPU work nor establishes memory dependencies. The caller must keep
 * resources valid until the backend has consumed them and arrange producer/consumer barriers.
 *
 * @param label diagnostic label; null or blank selects the default
 * @param pipeline borrowed native graphics pipeline
 * @param colorAttachments nonempty ordered color target views
 * @param depthAttachment optional depth target view
 * @param mesh borrowed indexed geometry
 * @param storageBindings storage-buffer bindings
 * @param sampledTextures sampled 2D texture bindings
 * @param storageImages storage 2D image bindings
 * @param sampledVolumes sampled 3D volume bindings
 * @param indirectCommands optional storage buffer with indirect-source usage; null selects direct draw
 * @param indirectOffset first indirect record byte offset, aligned to four bytes when indirect
 * @param indirectDrawCount positive number of indirect records when indirect
 * @param indirectStrideBytes distance between indirect records, at least 20 bytes and four-byte aligned
 * @param uniformBindings native uniform-buffer ranges
 * @param tableBindings read-only table leases resolved at submission time
 * @param scissor optional native target clip, intersected with target bounds by the backend
 * @param instanceCount positive direct instance count; must be one for an indirect draw,
 *        whose per-record instance count is read from the indirect buffer
 */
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
    /**
     * Normalizes null binding lists to empty immutable lists and copies supplied lists.
     * For indirect draws, checks the logical command-buffer range through the final
     * 20-byte indexed record, without requiring trailing stride padding. The indirect
     * offset, count and stride are not validated for a direct draw.
     * Pipeline/attachment compatibility, device limits, native liveness, resolved binding
     * uniqueness and GPU-produced record contents are not established by construction.
     *
     * @throws IllegalArgumentException if the pipeline, mesh or color targets are absent,
     *         a color target is null, instance count is invalid, or the indirect range is invalid
     * @throws NullPointerException if a binding list contains a null entry
     * @throws IllegalStateException if the indirect buffer layout has a runtime-sized tail
     */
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
        if (indirectCommands != null && !IndexedIndirectRange.fits(indirectCommands.descriptor(), indirectOffset,
                indirectDrawCount, indirectStrideBytes))
            throw new IllegalArgumentException("Invalid indexed-indirect draw range/count/stride");
    }

    /** Creates a draw with no uniform or table bindings, no scissor and one direct instance. Other arguments follow the canonical contract. */
    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, List<GpuTextureView> colors,
                            @Nullable GpuTextureView depth, GpuMeshHandle mesh,
                            List<StorageBinding> buffers, List<SampledTextureBinding> samplers,
                            List<StorageImageBinding> images, List<SampledVolumeBinding> volumes,
                            @Nullable RhiStorageBuffer indirectCommands, long indirectOffset,
                            int indirectDrawCount, int indirectStrideBytes) {
        this(label, pipeline, colors, depth, mesh, buffers, samplers, images, volumes,
                indirectCommands, indirectOffset, indirectDrawCount, indirectStrideBytes, List.of(), List.of());
    }

    /** Creates a draw with explicit uniform and table bindings, no scissor and one direct instance. Other arguments follow the canonical contract. */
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

    /**
     * Checks admission to ordered direct composition: triangle topology, exactly one
     * color target, no depth/indirect/image/volume bindings, and only sampled textures,
     * uniform buffers or non-writable storage declarations. Explicit storage bindings
     * must be non-writable. Sampling the same underlying color texture is rejected
     * even if its view differs. Table-derived bindings are resolved and checked later
     * by the native backend; this is not a full native validation or synchronization step.
     *
     * @throws IllegalArgumentException if a draw violates these admission constraints
     */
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

    /**
     * Resolves each borrowed frame table lease to its storage-buffer or sampled-texture
     * transport after checking backend ownership. Appends resolved bindings in table
     * declaration order to the corresponding existing binding list. A list is copied
     * only when a binding is appended. This operation does not extend lease lifetime,
     * allocate a table, or reject duplicate shader slots; the backend validates the result.
     *
     * @param backend active native backend against which leases are checked
     * @return immutable merged binding lists, or null if no table leases were supplied
     */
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

    /**
     * Merged binding lists returned by {@link #resolveTables(AdvancedShaderBackend)}.
     * That method supplies immutable lists; direct construction of this record does not copy them.
     *
     * @param storage storage-buffer bindings including resolved table transports
     * @param sampled sampled-texture bindings including resolved table transports
     */
    public record ResolvedTables(List<StorageBinding> storage, List<SampledTextureBinding> sampled) {}

    /** Creates a draw with a single indirect record and a 20-byte stride, or a direct draw when the buffer is null. Other arguments follow the canonical contract. */
    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, List<GpuTextureView> colors,
                            @Nullable GpuTextureView depth, GpuMeshHandle mesh,
                            List<StorageBinding> buffers, List<SampledTextureBinding> samplers,
                            List<StorageImageBinding> images, List<SampledVolumeBinding> volumes,
                            @Nullable RhiStorageBuffer indirectCommands, long indirectOffset) {
        this(label, pipeline, colors, depth, mesh, buffers, samplers, images, volumes,
                indirectCommands, indirectOffset, 1, 20);
    }

    /** Creates a direct draw with explicit sampled-volume bindings and one instance. Other arguments follow the canonical contract. */
    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, List<GpuTextureView> colors,
                            @Nullable GpuTextureView depth, GpuMeshHandle mesh,
                            List<StorageBinding> buffers, List<SampledTextureBinding> samplers,
                            List<StorageImageBinding> images, List<SampledVolumeBinding> volumes) {
        this(label, pipeline, colors, depth, mesh, buffers, samplers, images, volumes, null, 0L, 1, 20);
    }

    /** Creates a direct draw without sampled-volume bindings, using the ordered color target list. Other arguments follow the canonical contract. */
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

    /** Creates a direct draw with one color target and no sampled-volume bindings. Other arguments follow the canonical contract. */
    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, GpuTextureView colorAttachment,
                            @Nullable GpuTextureView depthAttachment, GpuMeshHandle mesh,
                            List<StorageBinding> storageBindings, List<SampledTextureBinding> sampledTextures,
                            List<StorageImageBinding> storageImages) {
        this(label, pipeline, List.of(colorAttachment), depthAttachment, mesh,
                storageBindings, sampledTextures, storageImages, List.of());
    }

    /** Creates a direct draw with one color target and only explicit storage-buffer bindings. Other arguments follow the canonical contract. */
    public PatchDrawCommand(String label, RhiPatchPipeline pipeline, GpuTextureView colorAttachment,
                            @Nullable GpuTextureView depthAttachment, GpuMeshHandle mesh,
                            List<StorageBinding> storageBindings) {
        this(label, pipeline, List.of(colorAttachment), depthAttachment, mesh,
                storageBindings, List.of(), List.of(), List.of());
    }

    /**
     * Returns the only color target for a single-target draw.
     *
     * @return the borrowed color attachment view
     * @throws IllegalStateException if more than one color attachment is declared
     */
    public GpuTextureView colorAttachment() {
        if (colorAttachments.size() != 1) {
            throw new IllegalStateException("Patch draw has " + colorAttachments.size() + " color attachments");
        }
        return colorAttachments.get(0);
    }
}
