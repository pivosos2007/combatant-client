/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.framegraph;

import java.util.Objects;

/**
 * Allocation requirements for a logical key, not an allocated resource or an ownership transfer.
 *
 * @param resource non-null logical identity
 * @param descriptor required for graph-owned resources; null for external resources
 */
public record FrameGraphResourceDeclaration(FrameGraphResourceKey resource,
                                            FrameGraphPhysicalResourceDescriptor descriptor) {
    /**
     * @throws NullPointerException if the key or a required descriptor is null
     * @throws IllegalArgumentException if external ownership or descriptor kind disagrees with the key
     */
    public FrameGraphResourceDeclaration {
        Objects.requireNonNull(resource, "resource");
        if (resource.lifetime() == FrameGraphResourceLifetime.EXTERNAL) {
            if (descriptor != null) throw new IllegalArgumentException("External resources cannot own allocations: " + resource.name());
        } else {
            Objects.requireNonNull(descriptor, "descriptor");
            if (descriptor.kind() != resource.kind()) {
                throw new IllegalArgumentException("Resource kind/descriptor mismatch for " + resource.name()
                        + ": " + resource.kind() + " vs " + descriptor.kind());
            }
        }
    }

    /** Declares an externally owned key without acquiring or retaining its native allocation. */
    public static FrameGraphResourceDeclaration external(FrameGraphResourceKey resource) {
        return new FrameGraphResourceDeclaration(resource, null);
    }
}
