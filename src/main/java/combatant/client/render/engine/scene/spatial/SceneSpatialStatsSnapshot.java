/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

/**
 * Snapshot of logical registry counts, independent of visibility or GPU submissions.
 *
 * @param records number of registered handles, including large objects
 * @param occupiedSections number of occupied cell buckets, not total memberships
 * @param largeObjects number of records in the separate large-object collection
 * @param maxSectionsPerRecord configured cell-membership limit per record
 * @param worldEpoch registry invalidation counter at capture
 */
public record SceneSpatialStatsSnapshot(
        int records,
        int occupiedSections,
        int largeObjects,
        int maxSectionsPerRecord,
        long worldEpoch
) {
}
