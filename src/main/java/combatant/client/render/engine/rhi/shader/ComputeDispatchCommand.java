/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

import java.util.List;

/**
 * Describes one native compute dispatch in workgroups, not individual shader invocations.
 * The command snapshots the binding lists but borrows the pipeline and their resources.
 * Construction neither retains native handles nor records GPU work or establishes memory
 * dependencies. Keep the resources valid for submission and observe their in-flight lifetime
 * rules. Dispatch checks the declared binding layout; device workgroup limits and shader
 * bounds remain caller obligations.
 *
 * @param label diagnostic label; null or blank selects the default
 * @param pipeline borrowed, open compute pipeline from the receiving backend
 * @param groupsX workgroup count along X; nonpositive values become one
 * @param groupsY workgroup count along Y; nonpositive values become one
 * @param groupsZ workgroup count along Z; nonpositive values become one
 * @param storageBindings storage buffer bindings; null selects an empty list
 * @param sampledTextures combined texture and sampler bindings; null selects an empty list
 * @param storageImages storage image bindings; null selects an empty list
 * @param storageVolumes storage volume bindings; null selects an empty list
 * @param sampledVolumes combined volume view and sampler bindings; null selects an empty list
 */
public record ComputeDispatchCommand(String label,
                                     RhiComputePipeline pipeline,
                                     int groupsX,
                                     int groupsY,
                                     int groupsZ,
                                     List<StorageBinding> storageBindings,
                                     List<SampledTextureBinding> sampledTextures,
                                     List<StorageImageBinding> storageImages,
                                     List<StorageVolumeBinding> storageVolumes,
                                     List<SampledVolumeBinding> sampledVolumes) {
    /**
     * Copies the binding lists and normalizes group counts. A zero-sized dispatch is
     * not representable: callers must skip submission themselves when no work is required.
     * No maximum group count, pipeline liveness or binding compatibility is checked here.
     *
     * @throws IllegalArgumentException if the pipeline is null
     * @throws NullPointerException if a binding list contains a null entry
     */
    public ComputeDispatchCommand {
        label = label == null || label.isBlank() ? "combatant-compute" : label;
        if (pipeline == null) throw new IllegalArgumentException("pipeline");
        groupsX = Math.max(1, groupsX);
        groupsY = Math.max(1, groupsY);
        groupsZ = Math.max(1, groupsZ);
        storageBindings = storageBindings == null || storageBindings.isEmpty()
                ? List.of()
                : List.copyOf(storageBindings);
        sampledTextures = sampledTextures == null || sampledTextures.isEmpty()
                ? List.of()
                : List.copyOf(sampledTextures);
        storageImages = storageImages == null || storageImages.isEmpty()
                ? List.of()
                : List.copyOf(storageImages);
        storageVolumes = storageVolumes == null || storageVolumes.isEmpty()
                ? List.of()
                : List.copyOf(storageVolumes);
        sampledVolumes = sampledVolumes == null || sampledVolumes.isEmpty()
                ? List.of()
                : List.copyOf(sampledVolumes);
    }

    /**
     * Creates a dispatch with no sampled-volume bindings. All other arguments use the
     * canonical constructor's defaults and validation.
     *
     * @param label diagnostic label
     * @param pipeline borrowed compute pipeline
     * @param groupsX X workgroup count
     * @param groupsY Y workgroup count
     * @param groupsZ Z workgroup count
     * @param storageBindings storage buffer bindings
     * @param sampledTextures sampled texture bindings
     * @param storageImages storage image bindings
     * @param storageVolumes storage volume bindings
     * @throws IllegalArgumentException if the pipeline is null
     * @throws NullPointerException if a binding list contains a null entry
     */
    public ComputeDispatchCommand(String label,
                                  RhiComputePipeline pipeline,
                                  int groupsX,
                                  int groupsY,
                                  int groupsZ,
                                  List<StorageBinding> storageBindings,
                                  List<SampledTextureBinding> sampledTextures,
                                  List<StorageImageBinding> storageImages,
                                  List<StorageVolumeBinding> storageVolumes) {
        this(label, pipeline, groupsX, groupsY, groupsZ, storageBindings, sampledTextures,
                storageImages, storageVolumes, List.of());
    }

    /**
     * Creates a dispatch with no volume bindings. All other arguments use the
     * canonical constructor's defaults and validation.
     *
     * @param label diagnostic label
     * @param pipeline borrowed compute pipeline
     * @param groupsX X workgroup count
     * @param groupsY Y workgroup count
     * @param groupsZ Z workgroup count
     * @param storageBindings storage buffer bindings
     * @param sampledTextures sampled texture bindings
     * @param storageImages storage image bindings
     * @throws IllegalArgumentException if the pipeline is null
     * @throws NullPointerException if a binding list contains a null entry
     */
    public ComputeDispatchCommand(String label,
                                  RhiComputePipeline pipeline,
                                  int groupsX,
                                  int groupsY,
                                  int groupsZ,
                                  List<StorageBinding> storageBindings,
                                  List<SampledTextureBinding> sampledTextures,
                                  List<StorageImageBinding> storageImages) {
        this(label, pipeline, groupsX, groupsY, groupsZ, storageBindings, sampledTextures,
                storageImages, List.of(), List.of());
    }
}
