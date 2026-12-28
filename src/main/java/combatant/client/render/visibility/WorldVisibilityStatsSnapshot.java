/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.visibility;

import java.util.List;

/**
 * Point-in-time counters exposed to diagnostics and tests. Render-frame and client-tick
 * counters are reset at their respective boundaries, so repeated HUD frames do not accumulate
 * ever-growing totals. Pending job and snapshot fields describe current state.
 */
public record WorldVisibilityStatsSnapshot(
        long entityChecks,
        long entitiesCulled,
        long blockEntityChecks,
        long blockEntitiesCulled,
        long blockEntityStatesExtracted,
        long tickedEntities,
        long skippedEntityTicks,
        int pendingJobs,
        int rejectedJobs,
        long snapshotGeneration,
        int snapshotSections,
        boolean snapshotReady) {

    /**
     * Returns short, separately drawn HUD lines. Labels precede numbers and each line updates
     * independently, so changing digits never shift neighboring metrics horizontally.
     */
    public List<String> debugLines() {
        long tickChecks = tickedEntities + skippedEntityTicks;
        return List.of(
                "visibility: " + (snapshotReady ? "ready" : "warming")
                        + ", sections " + snapshotSections,
                "visibility entities culled/checked: " + entitiesCulled + "/" + entityChecks,
                "visibility block entities culled/checked: " + blockEntitiesCulled + "/" + blockEntityChecks,
                "visibility ticks skipped/checked: " + skippedEntityTicks + "/" + tickChecks,
                "visibility queries pending/rejected: " + pendingJobs + "/" + rejectedJobs
        );
    }
}
