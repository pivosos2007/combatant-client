/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.textures.GpuTextureView;
import combatant.client.render.engine.rhi.GpuMeshHandle;
import java.util.List;

/**
 * Describes one or more indexed indirect draw records in a storage buffer. Each record
 * occupies 20 bytes: four unsigned 32-bit fields (index count, instance count, first index,
 * first instance) and a signed 32-bit base vertex at byte offset 12. Records are consumed
 * in the native API's field order, with first instance last.
 * The command borrows the pipeline, mesh, attachment and buffers, and snapshots binding
 * lists. It does not read or validate GPU-generated command contents, retain resources,
 * or establish synchronization between the producer and indirect-command consumption.
 * Both backends forward this to the shared graphics draw path with one color attachment
 * and no depth attachment, storage images, or volume bindings.
 *
 * @param label diagnostic label; null or blank selects the default
 * @param pipeline borrowed native graphics pipeline
 * @param colorAttachment borrowed color attachment view
 * @param mesh borrowed indexed mesh
 * @param indirectCommands borrowed storage buffer with indirect-source usage
 * @param indirectOffset zero-based byte offset of the first command, aligned to four bytes
 * @param storageBindings storage-buffer bindings; null selects an empty list
 * @param sampledTextures sampled texture bindings; null selects an empty list
 * @param drawCount positive number of records
 * @param strideBytes byte distance between records, at least 20 and divisible by four
 */
public record MeshIndirectDrawCommand(String label, RhiMeshPipeline pipeline,
                                      GpuTextureView colorAttachment, GpuMeshHandle mesh,
                                      RhiStorageBuffer indirectCommands, long indirectOffset,
                                      List<StorageBinding> storageBindings, List<SampledTextureBinding> sampledTextures,
                                      int drawCount, int strideBytes) {
    /**
     * Checks the logical byte range through the final 20-byte record without requiring
     * trailing stride padding. No native handle, shader-access or device draw-count limit
     * check is performed here. The indirect buffer need not be declared GPU-writable.
     *
     * @throws IllegalArgumentException if a required resource is absent, indirect usage
     *         is absent, or offset, count, stride or capacity constraints are violated
     * @throws NullPointerException if either binding list contains a null entry
     * @throws IllegalStateException if the command buffer layout has a runtime-sized tail
     */
    public MeshIndirectDrawCommand {
        if (pipeline == null || colorAttachment == null || mesh == null || indirectCommands == null)
            throw new IllegalArgumentException("Indirect draw requires pipeline, render target, mesh and command buffer");
        if (!IndexedIndirectRange.fits(indirectCommands.descriptor(), indirectOffset, drawCount, strideBytes))
            throw new IllegalArgumentException("Invalid indexed-indirect command range/count/stride");
        label = label == null || label.isBlank() ? "combatant-mesh-indirect" : label;
        storageBindings = storageBindings == null ? List.of() : List.copyOf(storageBindings);
        sampledTextures = sampledTextures == null ? List.of() : List.copyOf(sampledTextures);
    }

    /**
     * Describes exactly one indexed indirect record with a 20-byte stride.
     * Other arguments follow the canonical constructor's contract.
     *
     * @param label diagnostic label
     * @param pipeline borrowed graphics pipeline
     * @param colorAttachment borrowed color attachment view
     * @param mesh borrowed indexed mesh
     * @param indirectCommands indirect-source buffer
     * @param indirectOffset aligned byte offset of the command
     * @param storageBindings storage-buffer bindings
     * @param sampledTextures sampled texture bindings
     * @throws IllegalArgumentException if canonical argument constraints are violated
     * @throws NullPointerException if either binding list contains null
     * @throws IllegalStateException if the command buffer layout has a runtime-sized tail
     */
    public MeshIndirectDrawCommand(String label, RhiMeshPipeline pipeline,
                                   GpuTextureView colorAttachment, GpuMeshHandle mesh,
                                   RhiStorageBuffer indirectCommands, long indirectOffset,
                                   List<StorageBinding> storageBindings,
                                   List<SampledTextureBinding> sampledTextures) {
        this(label, pipeline, colorAttachment, mesh, indirectCommands, indirectOffset,
                storageBindings, sampledTextures, 1, 20);
    }
}
