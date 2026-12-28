/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.visibility;

import combatant.client.render.engine.core.policy.VisibilityProvider;
import combatant.client.render.engine.scene.spatial.SceneBoundingSphere;
import combatant.client.render.engine.scene.spatial.SceneSpatialRecord;
import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import combatant.client.render.engine.scene.spatial.SceneSpatialVisitor;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

/**
 * View-aware traversal over the shared spatial registry.
 *
 * <p>Section visibility rejects occupied cells (or the bounds of large records) using the
 * supplied view's provider; stable frustum rejection tests individual record bounds. In
 * section-based modes an occupied cell outside the stable frustum is rejected before the
 * provider or its records are visited, while large records remain individually tested.
 * Either layer can be disabled. These are conservative candidate tests, not proof of GPU
 * visibility.
 *
 * <p>The service borrows the render-thread-owned registry and uses mutable traversal scratch.
 * Calls must be serialized on that thread; visitors must not reenter traversal or mutate the
 * registry during enumeration. Counters accumulate across traversals sharing a frame identifier,
 * rather than representing unique records across all views.
 */
public final class SceneVisibilityService {
    private final SceneSpatialRegistry registry;
    private final LongOpenHashSet visitedHandles = new LongOpenHashSet();

    private long frameId = Long.MIN_VALUE;
    private long sectionsTested;
    private long sectionsRejected;
    private long sectionsFrustumRejected;
    private long groupsFrustumRejected;
    private long recordsConsidered;
    private long duplicateSectionRecordsSuppressed;
    private long largeRecordsConsidered;
    private long frustumRejected;
    private long recordsVisible;

    /**
     * Creates a traversal service over an existing live registry; ownership is not transferred.
     *
     * @param registry non-null spatial index to query
     * @throws IllegalArgumentException if the registry is null
     */
    public SceneVisibilityService(SceneSpatialRegistry registry) {
        if (registry == null) throw new IllegalArgumentException("spatial registry is required");
        this.registry = registry;
    }

    /**
     * Resets all counters and traversal scratch when the supplied frame identifier differs
     * from the current identifier. Repeated calls for the same identifier preserve counters.
     *
     * @param frameId identifier shared by queries belonging to the same frame
     */
    public void beginFrame(long frameId) {
        if (this.frameId == frameId) return;
        this.frameId = frameId;
        sectionsTested = 0L;
        sectionsRejected = 0L;
        sectionsFrustumRejected = 0L;
        groupsFrustumRejected = 0L;
        recordsConsidered = 0L;
        duplicateSectionRecordsSuppressed = 0L;
        largeRecordsConsidered = 0L;
        frustumRejected = 0L;
        recordsVisible = 0L;
        visitedHandles.clear();
    }

    /**
     * Traverses candidate records synchronously using the selected rejection layers.
     * Section-based modes enumerate occupied cells and then large records, suppressing duplicate
     * handles within this traversal. Other modes enumerate the registry directly. Enumeration
     * order is not a draw order. Section rejection is bypassed if the view has no active provider.
     * An early stop or exception leaves counters for the work already performed.
     *
     * @param view visibility and frame context, or null to skip traversal
     * @param mode requested policy, or null for section and frustum checks
     * @param visitor callback receiving borrowed records; false stops traversal immediately;
     *                null skips traversal
     * @return true if enumeration completed or was skipped, false if the visitor stopped it
     */
    public boolean visitVisible(SceneViewContext view, SceneVisibilityMode mode, SceneSpatialVisitor visitor) {
        if (view == null || visitor == null) return true;
        SceneVisibilityMode effectiveMode = mode == null ? SceneVisibilityMode.SECTION_AND_FRUSTUM : mode;
        beginFrame(view.frameId());
        visitedHandles.clear();

        if (effectiveMode == SceneVisibilityMode.NONE || effectiveMode == SceneVisibilityMode.FRUSTUM_ONLY) {
            return registry.visitAllRecords(record -> visitFine(record, view, effectiveMode.frustum(), visitor));
        }

        VisibilityProvider sectionProvider = view.sectionVisibilityProvider();
        boolean useSectionProvider = view.sectionVisibilityEnabled()
                && sectionProvider != null
                && sectionProvider != VisibilityProvider.ALWAYS_VISIBLE;
        boolean useSectionFrustum = effectiveMode.frustum();

        boolean completed = registry.visitGroups(group -> {
            int groupSections = group.sectionCount();
            if (useSectionFrustum && !view.isInStableFrustum(group.bounds())) {
                groupsFrustumRejected++;
                sectionsTested += groupSections;
                sectionsFrustumRejected += groupSections;
                return true;
            }
            return group.visitSections(section -> {
                sectionsTested++;
                if (useSectionFrustum && !view.isInStableFrustum(section.bounds())) {
                    sectionsFrustumRejected++;
                    return true;
                }
                if (useSectionProvider && !sectionProvider.isBoxVisible(section.bounds())) {
                    sectionsRejected++;
                    return true;
                }
                return section.visitRecords(record -> {
                    if (!visitedHandles.add(record.handle())) {
                        duplicateSectionRecordsSuppressed++;
                        return true;
                    }
                    return visitFine(record, view, effectiveMode.frustum(), visitor);
                });
            });
        });
        if (!completed) return false;

        return registry.visitLargeRecords(record -> {
            if (!visitedHandles.add(record.handle())) return true;
            largeRecordsConsidered++;
            if (useSectionProvider && !sectionProvider.isBoxVisible(record.bounds())) {
                sectionsRejected++;
                return true;
            }
            return visitFine(record, view, effectiveMode.frustum(), visitor);
        });
    }

    /**
     * Tests one record without changing traversal counters or consulting section membership.
     * If enabled, the section provider receives the record's own bounds, so this test need not
     * agree with enumeration through occupied cells. A missing stable frustum is fail-open.
     *
     * @param view visibility context, or null to admit the record
     * @param mode requested policy, or null for section and frustum checks
     * @param record candidate record, or null to return true
     * @return false if an enabled test rejects the record; true otherwise
     */
    public boolean isVisible(SceneViewContext view, SceneVisibilityMode mode, SceneSpatialRecord record) {
        if (view == null || record == null) return true;
        SceneVisibilityMode effectiveMode = mode == null ? SceneVisibilityMode.SECTION_AND_FRUSTUM : mode;
        if (effectiveMode.sectionVisibility() && view.sectionVisibilityEnabled()) {
            VisibilityProvider provider = view.sectionVisibilityProvider();
            if (provider != null && provider != VisibilityProvider.ALWAYS_VISIBLE
                    && !provider.isBoxVisible(record.bounds())) {
                return false;
            }
        }
        return !effectiveMode.frustum() || view.isInStableFrustum(record.bounds());
    }

    /**
     * Estimates the projected bounding-sphere diameter through the supplied view, using the
     * projection scale at the sphere center rather than exact projected silhouette bounds.
     *
     * @param view projection and viewport context
     * @param record record supplying its world-space bounding sphere
     * @return estimated diameter in framebuffer pixels, zero if either argument is null;
     *         positive infinity if the view has no stable projection or unusable clip W
     */
    public float projectedDiameterPixels(SceneViewContext view, SceneSpatialRecord record) {
        if (view == null || record == null) return 0.0f;
        SceneBoundingSphere sphere = record.sphere();
        return view.projectedSphereDiameterPixels(sphere.x(), sphere.y(), sphere.z(), sphere.radius());
    }

    /**
     * Captures the counters accumulated since the last frame-identifier change.
     *
     * @return detached snapshot; includes partially completed and repeated traversals
     */
    public SceneVisibilityStatsSnapshot statsSnapshot() {
        return new SceneVisibilityStatsSnapshot(
                sectionsTested,
                sectionsRejected,
                sectionsFrustumRejected,
                recordsConsidered,
                duplicateSectionRecordsSuppressed,
                largeRecordsConsidered,
                frustumRejected,
                recordsVisible,
                groupsFrustumRejected
        );
    }

    /** Counts a candidate, applies optional frustum rejection and forwards admitted records. */
    private boolean visitFine(SceneSpatialRecord record,
                              SceneViewContext view,
                              boolean useFrustum,
                              SceneSpatialVisitor visitor) {
        recordsConsidered++;
        if (useFrustum && !view.isInStableFrustum(record.bounds())) {
            frustumRejected++;
            return true;
        }
        recordsVisible++;
        return visitor.visit(record);
    }
}
