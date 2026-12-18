/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Borrowed single-mip image binding for native shader load/store operations.
 * The mip index is relative to the complete image, not its single-mip native view.
 * Keep the image alive through GPU use; constructing a binding does not retain it,
 * perform a layout transition or establish a memory dependency.
 *
 * @param binding nonnegative index in the pipeline's native resource namespace
 * @param image storage image supplying the selected mip
 * @param access requested shader access; {@code null} uses the image descriptor's access
 * @param mipLevel zero-based mip index in the image descriptor
 */
public record StorageImageBinding(int binding,
                                  RhiStorageImage image,
                                  StorageAccess access,
                                  int mipLevel) {
    /**
     * Resolves the access default and checks the declared mip range. The constructor does
     * not validate resource liveness or restrict explicit access to the descriptor's access;
     * the backend separately validates the shader slot, expected format and native view.
     *
     * @throws IllegalArgumentException if the binding is negative or the image is null
     * @throws IndexOutOfBoundsException if the mip is outside the descriptor's range
     */
    public StorageImageBinding {
        if (binding < 0) throw new IllegalArgumentException("binding");
        if (image == null) throw new IllegalArgumentException("image");
        access = access == null ? image.descriptor().access() : access;
        if (mipLevel < 0 || mipLevel >= image.descriptor().mipLevels()) {
            throw new IndexOutOfBoundsException("Storage image mip " + mipLevel
                    + " outside [0, " + image.descriptor().mipLevels() + ")");
        }
    }

    /**
     * Selects mip zero with the same access-default and validation rules as the canonical constructor.
     *
     * @param binding nonnegative native binding index
     * @param image storage image supplying the base mip
     * @param access requested access, or null to use the descriptor default
     * @throws IllegalArgumentException if the binding is negative or the image is null
     * @throws IndexOutOfBoundsException if the image has no mip zero
     */
    public StorageImageBinding(int binding, RhiStorageImage image, StorageAccess access) {
        this(binding, image, access, 0);
    }
}
