/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.rhi.shader;

/**
 * Reports rejection of a resource that does not match the receiving native backend.
 * The post-process recovery policy treats this exception, including wrapped instances,
 * as a transient resource mismatch rather than a reason to block compute for the session.
 *
 * <p>The GL and Vulkan volume copy/clear paths currently detect incompatible resource
 * implementation types. This exception is not proof of a device-generation mismatch;
 * a persistent wrong-backend argument can produce the same result. Nor does its absence
 * establish resource affinity or lifetime validity.
 */
public final class RhiResourceOwnershipException extends IllegalArgumentException {
    /** @param message diagnostic description of the rejected resource or operation */
    public RhiResourceOwnershipException(String message) {
        super(message);
    }
}
