/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.block.scaffold;

/**
 * Tick-based block-interaction cadence, independent of edge safety and placement history.
 * The caller records consumed interactions on the client thread; rejected attempts
 * leave the cadence unchanged.
 */
public final class ScaffoldPlacementGate {
    private static final double TICKS_PER_SECOND = 20.0;

    private long lastConsumedInteractionTick;
    private boolean hasConsumedInteraction;

    public ScaffoldPlacementGate() {
        reset();
    }

    /** Allows the first placement of a new session without a prior cadence delay. */
    public void reset() {
        lastConsumedInteractionTick = 0L;
        hasConsumedInteraction = false;
    }

    /**
     * Tests both the caller's extra delay and the time since the last consumed interaction.
     * @param nowTick current client tick in the same counter domain as the recorded tick
     * @param blocksPerSecond configured placement rate
     * @param extraDelayTicksLeft caller-owned additional delay; positive values block placement
     * @return whether the next attempt may proceed
     */
    public boolean isPlacementReady(long nowTick, double blocksPerSecond, int extraDelayTicksLeft) {
        if (extraDelayTicksLeft > 0) return false;
        if (!hasConsumedInteraction) return true;

        return nowTick - lastConsumedInteractionTick >= placementIntervalTicks(blocksPerSecond);
    }

    /**
     * Records a consumed interaction, including one that did not place a block.
     * This prevents repeated interactions with the same support from bypassing the rate limit.
     * @param nowTick current client tick
     */
    public void recordConsumedInteraction(long nowTick) {
        lastConsumedInteractionTick = nowTick;
        hasConsumedInteraction = true;
    }

    /** Fewest whole ticks between two placements that keeps the rate at or under {@code blocksPerSecond}. */
    static long placementIntervalTicks(double blocksPerSecond) {
        double safeBlocksPerSecond = Math.max(0.1, blocksPerSecond);
        return Math.max(1L, (long) Math.ceil(TICKS_PER_SECOND / safeBlocksPerSecond - 1.0E-9));
    }
}
