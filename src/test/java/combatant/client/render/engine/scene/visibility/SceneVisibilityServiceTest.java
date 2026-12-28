/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.scene.visibility;

import combatant.client.render.engine.core.policy.VisibilityProvider;
import combatant.client.render.engine.scene.SceneDrawClass;
import combatant.client.render.engine.scene.spatial.SceneSpatialPayload;
import combatant.client.render.engine.scene.spatial.SceneSpatialRecord;
import combatant.client.render.engine.scene.spatial.SceneSpatialRegistry;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class SceneVisibilityServiceTest {
    private static final SceneSpatialPayload PAYLOAD = new SceneSpatialPayload() {};
    private static final Vec3 CAMERA = new Vec3(100.0, 64.0, 100.0);

    @Test
    void sectionFrustumCullingSkipsProviderAndRecordsForOffscreenCells() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        long near = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(100.0, 64.0, 100.0, 102.0, 65.0, 102.0));
        long far = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(330.0, 64.0, 100.0, 332.0, 65.0, 102.0));
        AtomicInteger providerCalls = new AtomicInteger();
        VisibilityProvider provider = box -> {
            providerCalls.incrementAndGet();
            return true;
        };
        SceneVisibilityService service = new SceneVisibilityService(registry);
        SceneViewContext view = view(1L, provider);
        List<Long> visits = new ArrayList<>();

        assertTrue(service.visitVisible(view, SceneVisibilityMode.SECTION_AND_FRUSTUM,
                record -> visits.add(record.handle())));
        assertEquals(List.of(near), visits);
        assertFalse(visits.contains(far));
        assertEquals(1, providerCalls.get(), "the provider must not be consulted for offscreen sections");
        SceneVisibilityStatsSnapshot stats = service.statsSnapshot();
        assertEquals(2, stats.sectionsTested());
        assertEquals(0, stats.sectionsRejected());
        assertEquals(1, stats.sectionsFrustumRejected());
        assertEquals(1, stats.recordsConsidered());
        assertEquals(0, stats.duplicateSectionRecordsSuppressed());
        assertEquals(0, stats.largeRecordsConsidered());
        assertEquals(0, stats.frustumRejected());
        assertEquals(1, stats.recordsVisible());

        assertTrue(service.visitVisible(view, SceneVisibilityMode.SECTION_AND_FRUSTUM,
                record -> visits.add(record.handle())));
        assertEquals(2, providerCalls.get());
        assertEquals(4, service.statsSnapshot().sectionsTested());
        assertEquals(2, service.statsSnapshot().sectionsFrustumRejected());
        assertEquals(2, service.statsSnapshot().recordsVisible());

        SceneViewContext nextFrame = view(2L, provider);
        visits.clear();
        assertTrue(service.visitVisible(nextFrame, SceneVisibilityMode.SECTION_AND_FRUSTUM,
                record -> visits.add(record.handle())));
        assertEquals(List.of(near), visits);
        assertEquals(3, providerCalls.get());
        stats = service.statsSnapshot();
        assertEquals(2, stats.sectionsTested());
        assertEquals(1, stats.sectionsFrustumRejected());
        assertEquals(1, stats.recordsVisible());
    }

    @Test
    void modeLayersKeepTheirOriginalTraversalBoundaries() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        long near = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(100.0, 64.0, 100.0, 102.0, 65.0, 102.0));
        long far = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(330.0, 64.0, 100.0, 332.0, 65.0, 102.0));
        AtomicInteger providerCalls = new AtomicInteger();
        VisibilityProvider provider = box -> {
            providerCalls.incrementAndGet();
            return true;
        };
        SceneVisibilityService service = new SceneVisibilityService(registry);
        SceneViewContext view = view(10L, provider);

        List<Long> sectionOnly = new ArrayList<>();
        assertTrue(service.visitVisible(view, SceneVisibilityMode.SECTION_ONLY,
                record -> sectionOnly.add(record.handle())));
        assertEquals(2, sectionOnly.size());
        assertTrue(sectionOnly.containsAll(List.of(near, far)));
        assertEquals(2, providerCalls.get());
        assertEquals(0, service.statsSnapshot().sectionsFrustumRejected());

        List<Long> frustumOnly = new ArrayList<>();
        assertTrue(service.visitVisible(view(11L, provider), SceneVisibilityMode.FRUSTUM_ONLY,
                record -> frustumOnly.add(record.handle())));
        assertEquals(List.of(near), frustumOnly);
        assertEquals(2, providerCalls.get(), "frustum-only traversal does not query the section provider");
        SceneVisibilityStatsSnapshot frustumStats = service.statsSnapshot();
        assertEquals(0, frustumStats.sectionsTested());
        assertEquals(2, frustumStats.recordsConsidered());
        assertEquals(1, frustumStats.frustumRejected());
        assertEquals(1, frustumStats.recordsVisible());
    }

    @Test
    void providerRejectionStillAppliesOnlyToFrustumAdmittedSections() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(100.0, 64.0, 100.0, 102.0, 65.0, 102.0));
        registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(330.0, 64.0, 100.0, 332.0, 65.0, 102.0));
        AtomicInteger providerCalls = new AtomicInteger();
        VisibilityProvider rejectAll = box -> {
            providerCalls.incrementAndGet();
            return false;
        };
        SceneVisibilityService service = new SceneVisibilityService(registry);
        List<Long> visits = new ArrayList<>();

        assertTrue(service.visitVisible(view(20L, rejectAll), SceneVisibilityMode.SECTION_AND_FRUSTUM,
                record -> visits.add(record.handle())));
        assertTrue(visits.isEmpty());
        assertEquals(1, providerCalls.get(), "offscreen cells are rejected before the provider call");
        SceneVisibilityStatsSnapshot stats = service.statsSnapshot();
        assertEquals(2, stats.sectionsTested());
        assertEquals(1, stats.sectionsRejected());
        assertEquals(1, stats.sectionsFrustumRejected());
        assertEquals(0, stats.recordsConsidered());
        assertEquals(0, stats.recordsVisible());
    }

    @Test
    void recordSpanningOffscreenAndVisibleCellsIsVisitedOnceThroughItsVisibleCell() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        long spanning = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(100.0, 64.0, 100.0, 200.0, 65.0, 101.0));
        SceneVisibilityService service = new SceneVisibilityService(registry);
        List<Long> visits = new ArrayList<>();

        assertTrue(service.visitVisible(view(30L, box -> true), SceneVisibilityMode.SECTION_AND_FRUSTUM,
                record -> visits.add(record.handle())));
        assertEquals(List.of(spanning), visits);
        SceneVisibilityStatsSnapshot stats = service.statsSnapshot();
        assertEquals(7, stats.sectionsTested());
        assertEquals(6, stats.sectionsFrustumRejected());
        assertEquals(1, stats.recordsConsidered());
        assertEquals(0, stats.duplicateSectionRecordsSuppressed());
        assertEquals(1, stats.recordsVisible());
    }

    @Test
    void groupFrustumCullingSkipsOffscreenSupercellCellsWithSameCounters() {
        SceneSpatialRegistry registry = new SceneSpatialRegistry();
        long near = registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                new AABB(100.0, 64.0, 100.0, 102.0, 65.0, 102.0));
        // Four occupied sections in one coarse 64-block group, all outside the frustum.
        for (int sectionX = 20; sectionX < 24; sectionX++) {
            double x = sectionX * 16.0 + 1.0;
            registry.register(PAYLOAD, SceneDrawClass.CUSTOM,
                    new AABB(x, 64.0, 100.0, x + 1.0, 65.0, 101.0));
        }
        AtomicInteger providerCalls = new AtomicInteger();
        VisibilityProvider provider = box -> {
            providerCalls.incrementAndGet();
            return true;
        };
        SceneVisibilityService service = new SceneVisibilityService(registry);
        List<Long> visits = new ArrayList<>();

        assertTrue(service.visitVisible(view(40L, provider), SceneVisibilityMode.SECTION_AND_FRUSTUM,
                record -> visits.add(record.handle())));
        assertEquals(List.of(near), visits);
        assertEquals(1, providerCalls.get());
        SceneVisibilityStatsSnapshot stats = service.statsSnapshot();
        assertEquals(5, stats.sectionsTested());
        assertEquals(4, stats.sectionsFrustumRejected());
        assertEquals(1, stats.groupsFrustumRejected());
        assertEquals(1, stats.recordsConsidered());
        assertEquals(1, stats.recordsVisible());
        assertEquals(0, stats.sectionsRejected());
    }

    @Test
    void emptySnapshotCarriesTheSectionFrustumCounter() {
        assertEquals(0, SceneVisibilityStatsSnapshot.EMPTY.sectionsFrustumRejected());
        assertEquals(0, SceneVisibilityStatsSnapshot.EMPTY.groupsFrustumRejected());
        assertEquals(9, SceneVisibilityStatsSnapshot.class.getRecordComponents().length);
    }

    private static SceneViewContext view(long frameId, VisibilityProvider provider) {
        Matrix4f identity = new Matrix4f();
        return SceneViewContext.secondary(frameId, SceneViewType.DEBUG, CAMERA,
                        identity, identity, 1920, 1080, false)
                .withSectionVisibility(provider);
    }
}
