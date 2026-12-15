/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.framegraph;

import combatant.client.render.engine.rhi.shader.Std430StructLayout;
import combatant.client.render.engine.rhi.shader.StorageBufferDescriptor;

/**
 * Physical requirements for a graph-owned storage or indirect buffer. Allocation
 * compatibility includes the upload policy, not just the shader-visible layout.
 *
 * @param buffer non-null storage descriptor; its label is diagnostic only
 */
public record FrameGraphBufferDescriptor(StorageBufferDescriptor buffer)
        implements FrameGraphPhysicalResourceDescriptor {
    /** @throws IllegalArgumentException if the storage descriptor is null */
    public FrameGraphBufferDescriptor {
        if (buffer == null) throw new IllegalArgumentException("buffer");
    }

    @Override
    public FrameGraphResourceKind kind() {
        return FrameGraphResourceKind.BUFFER;
    }

    /** Returns logical element capacity in bytes, excluding backend alignment and upload rings. */
    @Override
    public long approximateByteSize() {
        return buffer.byteSize();
    }

    /**
     * Tests shader read/write access declared by the descriptor, not device capability
     * or whether the buffer has already been populated.
     *
     * @param access requested graph access, or {@code null}
     * @return whether all requested access directions are permitted
     */
    @Override
    public boolean supports(FrameGraphAccess access) {
        if (access == null) return false;
        return (!access.reads() || buffer.access().readable())
                && (!access.writes() || buffer.access().writable());
    }

    /**
     * Tests whether two logical resources can share one physical allocation, ignoring
     * labels but requiring identical layout, capacity, access and upload policy.
     * This does not establish lifetime disjointness or permission to overwrite in-flight data.
     *
     * @param other candidate physical requirements
     * @return whether the allocation contracts match
     */
    @Override
    public boolean aliasCompatible(FrameGraphPhysicalResourceDescriptor other) {
        if (!(other instanceof FrameGraphBufferDescriptor value)) return false;
        StorageBufferDescriptor a = buffer;
        StorageBufferDescriptor b = value.buffer;
        return a.elementCapacity() == b.elementCapacity()
                && a.access() == b.access()
                && a.indirectSource() == b.indirectSource()
                && a.gpuOwned() == b.gpuOwned()
                && a.staticUpload() == b.staticUpload()
                && a.appendOnly() == b.appendOnly()
                && layoutCompatible(a.elementLayout(), b.elementLayout());
    }

    @Override
    public String debugDescription() {
        return "bytes=" + buffer.byteSize() + " capacity=" + buffer.elementCapacity()
                + " stride=" + buffer.elementLayout().arrayStride() + " access=" + buffer.access()
                + " indirect=" + buffer.indirectSource() + " gpuOwned=" + buffer.gpuOwned()
                + " staticUpload=" + buffer.staticUpload() + " appendOnly=" + buffer.appendOnly();
    }

    /** Compares the structural std430 layout rather than the identity of its builder result. */
    private static boolean layoutCompatible(Std430StructLayout a, Std430StructLayout b) {
        if (a == b) return true;
        return a.size() == b.size() && a.alignment() == b.alignment()
                && a.arrayStride() == b.arrayStride() && a.members().equals(b.members());
    }
}
