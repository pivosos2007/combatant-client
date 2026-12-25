/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.shader;

/**
 * Declared shader read/write directions for storage resources. These flags describe
 * allowed accesses, not memory barriers, GPU completion or CPU upload permission.
 */
public enum StorageAccess {
    READ_ONLY(true, false),
    WRITE_ONLY(false, true),
    READ_WRITE(true, true);

    private final boolean readable;
    private final boolean writable;

    /** Records the independently allowed shader access directions. */
    StorageAccess(boolean readable, boolean writable) {
        this.readable = readable;
        this.writable = writable;
    }

    /** Returns whether shader reads are declared. */
    public boolean readable() {
        return readable;
    }

    /** Returns whether shader writes are declared. */
    public boolean writable() {
        return writable;
    }

    /**
     * Returns true when actual binding access is no broader than the access declared by
     * the shader resource slot. This does not inspect a native buffer or enforce synchronization.
     *
     * @param actual requested access, or null
     * @return whether the requested directions form a subset of this declaration; false for null
     */
    public boolean allows(StorageAccess actual) {
        if (actual == null) return false;
        return (!actual.readable || readable) && (!actual.writable || writable);
    }
}
