/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

/**
 * Defers an air-jump request from the raw key callback to the player's
 * movement-input tick. The jump is applied only while still airborne, exactly
 * once, and in the same tick as the jump-flagged input packet.
 */
final class AirJumpQueue {
    private boolean pending;

    void request() {
        pending = true;
    }

    boolean pending() {
        return pending;
    }

    /** Consumes the queued request once; false when cancelled or nothing was queued. */
    boolean consume(boolean canApply) {
        if (!pending) return false;
        pending = false;
        return canApply;
    }

    void clear() {
        pending = false;
    }
}