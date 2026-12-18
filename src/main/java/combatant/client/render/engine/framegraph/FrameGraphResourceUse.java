/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import java.util.Objects;

/**
 * Whole-resource access declaration; no subresource, byte range or native handle is retained.
 * Declare a key once per pass, using READ_WRITE when both directions are needed.
 *
 * @param resource non-null logical identity
 * @param access non-null access direction
 */
public record FrameGraphResourceUse(FrameGraphResourceKey resource, FrameGraphAccess access) {
    /** @throws NullPointerException if either component is null */
    public FrameGraphResourceUse {
        Objects.requireNonNull(resource, "resource");
        Objects.requireNonNull(access, "access");
    }

    public static FrameGraphResourceUse read(FrameGraphResourceKey resource) {
        return new FrameGraphResourceUse(resource, FrameGraphAccess.READ);
    }

    public static FrameGraphResourceUse write(FrameGraphResourceKey resource) {
        return new FrameGraphResourceUse(resource, FrameGraphAccess.WRITE);
    }

    public static FrameGraphResourceUse readWrite(FrameGraphResourceKey resource) {
        return new FrameGraphResourceUse(resource, FrameGraphAccess.READ_WRITE);
    }
}
