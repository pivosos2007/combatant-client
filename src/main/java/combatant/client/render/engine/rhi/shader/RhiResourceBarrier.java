/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import java.util.List;

/**
 * Describes a dependency between earlier and later GPU operations in the active backend's command stream.
 * This is not a CPU completion fence, queue-family ownership transfer or general resource state transition.
 *
 * <p>Empty resource lists collectively request a global dependency. On Vulkan, nonempty lists
 * select whole buffer allocations and all declared color mip levels of the listed images and volumes.
 * The image barriers use GENERAL layout; volume preparation may first establish that layout.
 * OpenGL selects global memory-barrier bits from the destination stage and resource categories,
 * rather than restricting visibility to individual objects. Baseline GL may omit a raster/transfer
 * barrier or reject a shader-memory dependency when the required entry point is unavailable.</p>
 *
 * @param sourceStage stage scope of preceding operations
 * @param sourceAccess access scope of preceding operations
 * @param destinationStage stage scope of subsequent operations
 * @param destinationAccess access scope of subsequent operations
 * @param buffers borrowed storage buffers; null is equivalent to an empty list
 * @param images borrowed storage images; null is equivalent to an empty list
 * @param volumes borrowed storage volumes; null is equivalent to an empty list
 */
public record RhiResourceBarrier(Stage sourceStage,
                                 Access sourceAccess,
                                 Stage destinationStage,
                                 Access destinationAccess,
                                 List<RhiStorageBuffer> buffers,
                                 List<RhiStorageImage> images,
                                 List<RhiStorageVolume> volumes) {
    /** Execution scope, not an individual shader stage or a queue identifier. */
    public enum Stage {
        /** Compute shader execution. */
        COMPUTE,
        /** Vertex shader and vertex input fetch stages. */
        VERTEX,
        /** Fragment shader and attachment output stages. */
        FRAGMENT,
        /** Graphics pipeline execution, including all graphics shader and attachment operations. */
        GRAPHICS,
        /** Indirect command consumption; Vulkan lowers this scope to indirect-command reads. */
        INDIRECT,
        /** Transfer operations. */
        TRANSFER,
        /** All command stages; does not by itself make a resource-specific dependency global. */
        ALL
    }
    /** Requested memory access scope; the backend may lower it to a broader or stage-specific mask. */
    public enum Access {
        /** Coarse read accesses across the selected stage. */
        READ,
        /** Coarse write accesses across the selected stage. */
        WRITE,
        /** Coarse read and write accesses across the selected stage. */
        READ_WRITE,
        /** Indirect draw/dispatch command buffer read. */
        INDIRECT_READ,
        /** Vertex attribute fetch read. */
        VERTEX_READ,
        /** Index buffer fetch read. */
        INDEX_READ,
        /** Uniform buffer read. */
        UNIFORM_READ,
        /** Sampled texture read. */
        SAMPLED_READ,
        /** Storage buffer or storage image read. */
        STORAGE_READ,
        /** Storage buffer or storage image write. */
        STORAGE_WRITE,
        /** Storage buffer or storage image read/write feedback. */
        STORAGE_READ_WRITE,
        /** Color/depth attachment read (load, blend or depth test). */
        ATTACHMENT_READ,
        /** Color attachment write. */
        ATTACHMENT_WRITE,
        /** Depth attachment read (depth test). */
        DEPTH_READ,
        /** Depth attachment write. */
        DEPTH_WRITE,
        /** Transfer source read. */
        TRANSFER_READ,
        /** Transfer destination write. */
        TRANSFER_WRITE;

        /** Whether this access selects the stage-wide coarse mask. */
        public boolean coarse() {
            return this == READ || this == WRITE || this == READ_WRITE;
        }

        /** Whether this access targets shader storage buffers or storage images. */
        public boolean storage() {
            return this == STORAGE_READ || this == STORAGE_WRITE || this == STORAGE_READ_WRITE;
        }
    }

    /**
     * Snapshots the resource lists without acquiring ownership of their elements.
     * Resource liveness and backend affinity are checked by the consumer, not by this constructor.
     *
     * @throws IllegalArgumentException if any stage or access scope is null
     * @throws NullPointerException if a resource list contains a null element
     */
    public RhiResourceBarrier {
        if (sourceStage == null || sourceAccess == null
                || destinationStage == null || destinationAccess == null) {
            throw new IllegalArgumentException("Barrier stage/access must be explicit");
        }
        buffers = buffers == null || buffers.isEmpty() ? List.of() : List.copyOf(buffers);
        images = images == null || images.isEmpty() ? List.of() : List.copyOf(images);
        volumes = volumes == null || volumes.isEmpty() ? List.of() : List.copyOf(volumes);
    }

    /**
     * Creates a dependency without explicitly listed volume resources.
     * An empty buffer and image list still requests a global dependency.
     */
    public RhiResourceBarrier(Stage sourceStage,
                              Access sourceAccess,
                              Stage destinationStage,
                              Access destinationAccess,
                              List<RhiStorageBuffer> buffers,
                              List<RhiStorageImage> images) {
        this(sourceStage, sourceAccess, destinationStage, destinationAccess, buffers, images, List.of());
    }
}
