/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.instance;

/**
 * Logical registry counters, not GPU submission or visibility-query counts. Accumulated
 * counters reset at a distinct frame opening, not on every traversal or world reset.
 *
 * @param instances current registered instance count
 * @param frameId last opened frame identifier, or {@link Long#MIN_VALUE} after reset
 * @param visibleVisits owned instances visited with LOD resolution, including repeated visits
 * @param lodChanges visits whose selected level differs from retained history, including initial selection
 * @param transformUpdates changed-matrix updates admitted by the owner
 * @param spatialUpdates updates for which the spatial registry returned true
 * @param discontinuities changed-matrix updates requesting a cut; excludes unchanged-matrix cuts
 */
public record SceneInstanceStatsSnapshot(
        int instances,
        long frameId,
        long visibleVisits,
        long lodChanges,
        long transformUpdates,
        long spatialUpdates,
        long discontinuities
) {
}
