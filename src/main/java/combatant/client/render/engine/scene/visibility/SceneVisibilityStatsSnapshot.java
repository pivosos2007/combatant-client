/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.visibility;

/**
 * Immutable snapshot of logical traversal counters, not GPU occlusion or draw statistics.
 * Counts accumulate over traversal calls in the same frame and may include early-stopped work.
 *
 * @param sectionsTested occupied section cells reached, including cells culled by the frustum
 *                       and cells visited without an active provider
 * @param sectionsRejected provider rejections of cells and large-record bounds; can exceed sectionsTested
 * @param sectionsFrustumRejected occupied section cells rejected by the stable frustum before provider or record work
 * @param recordsConsidered candidates reaching the fine stage, including frustum rejections
 * @param duplicateSectionRecordsSuppressed repeated section memberships skipped within traversals
 * @param largeRecordsConsidered unique large-record visits in section-based traversals, before provider rejection
 * @param frustumRejected fine-stage candidates rejected by the stable frustum
 * @param recordsVisible candidates forwarded to visitors, including the record at an early stop
 * @param groupsFrustumRejected coarse section groups rejected by the stable frustum before cell work
 */
public record SceneVisibilityStatsSnapshot(
        long sectionsTested,
        long sectionsRejected,
        long sectionsFrustumRejected,
        long recordsConsidered,
        long duplicateSectionRecordsSuppressed,
        long largeRecordsConsidered,
        long frustumRejected,
        long recordsVisible,
        long groupsFrustumRejected
) {
    /** All counters zero, for callers without a recorded traversal. */
    public static final SceneVisibilityStatsSnapshot EMPTY = new SceneVisibilityStatsSnapshot(0, 0, 0, 0, 0, 0, 0, 0, 0);
}
