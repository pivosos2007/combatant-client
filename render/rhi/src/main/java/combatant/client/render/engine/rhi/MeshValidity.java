/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.rhi;

/**
 * Validity probe attached to a borrowed mesh handle. The probe is evaluated when a draw is
 * validated, not when the handle is constructed; it neither owns resources nor performs
 * synchronization. Implementations must be safe to query from the thread that submits the draw
 * and must not return true for an allocation whose pending uploads were rejected.
 */
@FunctionalInterface
public interface MeshValidity {
    /** Shared probe for handles whose lifetime is governed only by their owning resource. */
    MeshValidity ALWAYS_VALID = () -> true;

    /** @return whether the handle still describes an admissible mesh allocation */
    boolean isValid();
}
