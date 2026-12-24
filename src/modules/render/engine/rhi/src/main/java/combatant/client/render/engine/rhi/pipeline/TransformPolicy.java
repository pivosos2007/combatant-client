/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi.pipeline;

/**
 * Logical transform admission policy for pipeline metadata. It describes whether an explicit
 * object transform is accepted by a draw; it does not allocate or populate a uniform block.
 */
public enum TransformPolicy {
    NONE,
    FRAME,
    OBJECT,
    EXTENDED;

    /** @return true only for OBJECT or EXTENDED, which admit an explicit object transform */
    public boolean supportsObjectTransform() {
        return this == OBJECT || this == EXTENDED;
    }
}
