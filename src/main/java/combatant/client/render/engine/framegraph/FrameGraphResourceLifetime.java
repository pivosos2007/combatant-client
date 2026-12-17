/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

/** Logical ownership and reuse policy, not a GPU completion or destruction guarantee. */
public enum FrameGraphResourceLifetime {
    /** Graph-owned storage; requires a prior write before reading and may alias disjoint intervals. */
    TRANSIENT,
    /** Graph-owned storage with a dedicated allocation; initial contents are not checked by the compiler. */
    PERSISTENT,
    /** Externally owned resource; no physical allocation is planned by this graph. */
    EXTERNAL
}
