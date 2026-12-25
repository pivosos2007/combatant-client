/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import java.util.EnumSet;
import java.util.Set;

/**
 * Immutable logical view selection for a native 3D image. Mips form a contiguous
 * range, each covering the complete XYZ extent at that level. This descriptor
 * neither identifies an allocation nor creates a native view.
 *
 * @param baseMipLevel zero-based level in the original image
 * @param mipLevels number of consecutive levels; storage usage requires exactly one
 * @param usages nonempty immutable set of requested shader uses
 */
public record VolumeViewDescriptor(int baseMipLevel,
                                   int mipLevels,
                                   Set<Usage> usages) {
    /**
     * Shader operations that the selected view may expose; these do not add usage to the image allocation.
     */
    public enum Usage { SAMPLED, STORAGE }

    /**
     * Validates the logical selection and snapshots the usage set. Image bounds and
     * allocation usage are checked when the descriptor is attached to a volume.
     *
     * @throws IllegalArgumentException if the base mip is negative, the count is nonpositive,
     *                                  usage is absent, or storage spans multiple levels
     * @throws NullPointerException if the usage set contains a null entry
     */
    public VolumeViewDescriptor {
        if (baseMipLevel < 0) throw new IllegalArgumentException("baseMipLevel");
        if (mipLevels < 1) throw new IllegalArgumentException("mipLevels");
        usages = usages == null || usages.isEmpty() ? Set.of() : Set.copyOf(usages);
        if (usages.isEmpty()) throw new IllegalArgumentException("Volume view requires at least one usage");
        if (usages.contains(Usage.STORAGE) && mipLevels != 1) {
            throw new IllegalArgumentException("Storage volume views must select exactly one mip level");
        }
    }

    /**
     * Selects a contiguous range for sampling.
     *
     * @param baseMipLevel first level in the original image
     * @param mipLevels positive number of levels
     * @return a sampled-only selection
     * @throws IllegalArgumentException if the base or count is invalid
     */
    public static VolumeViewDescriptor sampled(int baseMipLevel, int mipLevels) {
        return new VolumeViewDescriptor(baseMipLevel, mipLevels, EnumSet.of(Usage.SAMPLED));
    }

    /**
     * @param mipLevel nonnegative level in the original image
     * @return a sampled-only selection of one level
     * @throws IllegalArgumentException if the level is negative
     */
    public static VolumeViewDescriptor sampledMip(int mipLevel) {
        return sampled(mipLevel, 1);
    }

    /**
     * @param mipLevel nonnegative level in the original image
     * @return a load/store-only selection of one level
     * @throws IllegalArgumentException if the level is negative
     */
    public static VolumeViewDescriptor storage(int mipLevel) {
        return new VolumeViewDescriptor(mipLevel, 1, EnumSet.of(Usage.STORAGE));
    }

    /**
     * @param mipLevel nonnegative level in the original image
     * @return a single-level selection requiring both sampled and storage usage
     * @throws IllegalArgumentException if the level is negative
     */
    public static VolumeViewDescriptor sampledStorage(int mipLevel) {
        return new VolumeViewDescriptor(mipLevel, 1, EnumSet.of(Usage.SAMPLED, Usage.STORAGE));
    }

    /**
     * @return whether this selection permits sampling
     */
    public boolean sampled() {
        return usages.contains(Usage.SAMPLED);
    }

    /**
     * @return whether this selection permits shader image load/store
     */
    public boolean storage() {
        return usages.contains(Usage.STORAGE);
    }
}
