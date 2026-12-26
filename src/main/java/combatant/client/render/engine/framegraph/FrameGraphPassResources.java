/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.framegraph;

import java.util.List;

/**
 * Minimal ordered pass declaration consumed by physical resource planning.
 * Scheduler phases, execution domains and callback ownership remain outside the planner.
 */
public interface FrameGraphPassResources {
    /** Identifier used to reject duplicate plans and report invalid accesses. */
    String label();

    /** Ordered logical resource accesses for this pass. */
    List<FrameGraphResourceUse> resources();
}
