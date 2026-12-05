/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

/**
 * A client-thread observation at the indicated game tick and completed entity-tick sequence.
 * Revision identifies the capture, not a proof that its dependencies remain unchanged.
 */
public record WorldObservationStamp(long worldEpoch, String dimension, long gameTick, long entityTick,
                                    Phase phase, long revision, long observedWorldRevision) {
    public enum Phase { LIVE_QUERY }
}
