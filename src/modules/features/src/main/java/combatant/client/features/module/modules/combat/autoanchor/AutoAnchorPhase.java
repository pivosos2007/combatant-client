/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autoanchor;

/**
 * Local reservation phases for one anchor cell. An observation can advance,
 * retain, retry or release a phase; it cannot establish server acknowledgement.
 * The reducer is pure and does not reserve cadence or execute an interaction.
 */
public enum AutoAnchorPhase {
    /** A replaceable cell reserved for placement. */
    PLACING,
    /** A consumed local placement interaction, awaiting an observed anchor. */
    WAITING_FOR_ANCHOR,
    /** An observed uncharged anchor reserved for charging. */
    CHARGING,
    /** A consumed local charge interaction, awaiting a positive charge count. */
    WAITING_FOR_CHARGE,
    /** An observed charged anchor reserved for detonation. */
    DETONATING,
    /** A consumed local detonation interaction, awaiting disappearance. */
    WAITING_FOR_DETONATION;

    /** Maximum placement observation interval, in elapsed milliseconds. */
    private static final long PLACE_TIMEOUT_MS = 2500L;
    /** Charge/detonation retry interval, in elapsed milliseconds. */
    private static final long ACTION_TIMEOUT_MS = 750L;

    /**
     * Classifies ownership of the placement setting and cadence.
     * @return true for active placement or placement observation
     */
    public boolean isPlacement() {
        return this == PLACING || this == WAITING_FOR_ANCHOR;
    }

    /**
     * Distinguishes observation waits from phases that may submit an action.
     * @return true for a waiting phase
     */
    public boolean isWaiting() {
        return this == WAITING_FOR_ANCHOR || this == WAITING_FOR_CHARGE || this == WAITING_FOR_DETONATION;
    }

    /**
     * Resolves the next phase against a single observation of the reserved cell.
     * Anchor appearance, positive charge during charge wait, and disappearance
     * during existing-anchor phases take precedence over expiration. A remaining
     * charge/detonation wait can retry only at its deadline; placement timeout
     * releases the reservation. A retry must be evaluated and admitted separately.
     *
     * @param anchorPresent whether the current cell contains a respawn anchor
     * @param charges observed anchor charge count (zero when absent)
     * @param waitedMs nonnegative elapsed milliseconds in the current waiting phase;
     *                 ignored in active phases
     * @return the next phase (possibly this phase), or {@code null} to release the reservation
     */
    public AutoAnchorPhase observe(boolean anchorPresent, int charges, long waitedMs) {
        AutoAnchorPhase active = charges > 0 ? DETONATING : CHARGING;
        return switch (this) {
            case PLACING -> anchorPresent ? active : PLACING;
            case WAITING_FOR_ANCHOR -> anchorPresent ? active
                    : waitedMs >= PLACE_TIMEOUT_MS ? null : WAITING_FOR_ANCHOR;
            case CHARGING, DETONATING -> anchorPresent ? active : null;
            case WAITING_FOR_CHARGE -> !anchorPresent ? null : charges > 0 ? DETONATING
                    : waitedMs >= ACTION_TIMEOUT_MS ? CHARGING : WAITING_FOR_CHARGE;
            case WAITING_FOR_DETONATION -> !anchorPresent ? null
                    : waitedMs >= ACTION_TIMEOUT_MS ? active : WAITING_FOR_DETONATION;
        };
    }
}
