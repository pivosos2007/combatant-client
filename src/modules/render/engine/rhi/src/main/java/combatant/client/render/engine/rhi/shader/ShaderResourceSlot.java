/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

import com.mojang.renderpearl.api.GpuFormat;

/**
 * Declares one resource slot in the common native-shader binding namespace.
 * The slot describes permitted access and an optional expected image format; it neither holds
 * a resource nor verifies that a shader or active device supports the declaration.
 *
 * @param binding nonnegative binding number
 * @param kind resource category
 * @param access declared shader access; null defaults to READ_WRITE before validation
 * @param format optional expected format for storage images, storage volumes or sampled volumes
 */
public record ShaderResourceSlot(int binding,
                                 ShaderResourceKind kind,
                                 StorageAccess access,
                                 GpuFormat format) {
    /**
     * Checks declaration-level constraints. Uniform buffers and sampled volumes require explicit
     * read-only access; a null access is therefore invalid for those kinds.
     *
     * @throws IllegalArgumentException if the binding is negative, kind is null, format is supplied
     *         for another kind, or a read-only kind is declared with broader access
     */
    public ShaderResourceSlot {
        if (binding < 0) throw new IllegalArgumentException("binding");
        if (kind == null) throw new IllegalArgumentException("kind");
        access = access == null ? StorageAccess.READ_WRITE : access;
        if (format != null && kind != ShaderResourceKind.STORAGE_IMAGE
                && kind != ShaderResourceKind.STORAGE_VOLUME
                && kind != ShaderResourceKind.SAMPLED_VOLUME) {
            throw new IllegalArgumentException("Expected format is only valid for storage image/volume or sampled-volume slots");
        }
        if ((kind == ShaderResourceKind.SAMPLED_VOLUME || kind == ShaderResourceKind.UNIFORM_BUFFER)
                && access != StorageAccess.READ_ONLY) {
            throw new IllegalArgumentException(kind + " slots must be READ_ONLY");
        }
    }

    /** Creates a slot without an expected format, subject to the same access and binding constraints. */
    public ShaderResourceSlot(int binding, ShaderResourceKind kind, StorageAccess access) {
        this(binding, kind, access, null);
    }
}
