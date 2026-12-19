/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

/**
 * Phase within a single client tick at which a packet was observed.
 */
public enum PacketPhase {
    PRE_MOVE,
    MOVE,
    POST_MOVE,
    TICK_END,
    INCOMING
}
