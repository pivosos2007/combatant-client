/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NetworkStatsUtilTest {
    @Test
    void tickRateObservationRetainsItsOwnValueAndExpiry() {
        var first = new NetworkStatsUtil.TabTps(22f, 1_000L);
        var next = new NetworkStatsUtil.TabTps(12.5f, 3_000L);

        assertEquals(20f, first.value());
        assertEquals(12.5f, next.value());
        assertTrue(first.usableAt(4_000L));
        assertFalse(first.usableAt(4_001L));
        assertTrue(next.usableAt(4_001L));
        assertFalse(new NetworkStatsUtil.TabTps(Float.NaN, 1_000L).usableAt(1_000L));
        assertFalse(new NetworkStatsUtil.TabTps(-1f, 1_000L).usableAt(1_000L));
    }

    @Test
    void zeroLatencyRemainsUsableAtTheInclusiveExpiryBoundary() {
        var observation = new NetworkStatsUtil.TabPing(-10, 1_000L);
        assertEquals(0, observation.value());
        assertTrue(observation.usableAt(4_000L));
        assertFalse(observation.usableAt(4_001L));
    }

    @Test
    void futureObservationsAreNotFresh() {
        assertFalse(new NetworkStatsUtil.TabPing(45, 1_000L).usableAt(999L));
        assertFalse(new NetworkStatsUtil.TabTps(12f, 1_000L).usableAt(999L));
        assertTrue(new NetworkStatsUtil.TabPing(45, -1_000L).usableAt(-500L));
    }

    @Test
    void samplesOneWindowWithoutDoubleCountingIntermediateReads() {
        var estimator = new NetworkStatsUtil.ClientTpsEstimator();
        Object connection = new Object();
        Object world = new Object();

        assertEquals(20f, estimator.sample(connection, world, 100, 0));
        assertEquals(20f, estimator.sample(connection, world, 102, 250));
        assertEquals(20f, estimator.sample(connection, world, 104, 499));
        assertEquals(10f, estimator.sample(connection, world, 105, 500));
        assertEquals(10f, estimator.sample(connection, world, 106, 750));
        assertEquals(2f, estimator.sample(connection, world, 106, 1_000));
        assertEquals(20f, estimator.sample(connection, world, 1_000, 1_500));
        assertEquals(0f, estimator.sample(connection, world, 1_000, 2_000));
    }

    @Test
    void changingWorldOrConnectionDiscardsTheOldEstimate() {
        var estimator = new NetworkStatsUtil.ClientTpsEstimator();
        Object firstConnection = new Object();
        Object nextConnection = new Object();
        Object firstWorld = new Object();
        Object nextWorld = new Object();

        estimator.sample(firstConnection, firstWorld, 100, 0);
        assertEquals(6f, estimator.sample(firstConnection, firstWorld, 103, 500));
        assertEquals(20f, estimator.sample(firstConnection, nextWorld, 10_000, 550));
        assertEquals(8f, estimator.sample(firstConnection, nextWorld, 10_004, 1_050));
        assertEquals(20f, estimator.sample(nextConnection, nextWorld, 10_005, 1_100));
        assertEquals(4f, estimator.sample(nextConnection, nextWorld, 10_007, 1_600));
    }

    @Test
    void missingWorldOrIntegratedServerInvalidatesTheSamplingScope() {
        var estimator = new NetworkStatsUtil.ClientTpsEstimator();
        Object connection = new Object();
        Object world = new Object();
        estimator.sample(connection, world, 100, 100);
        assertEquals(4f, estimator.sample(connection, world, 102, 600));
        assertEquals(20f, estimator.reset());
        assertEquals(20f, estimator.reset());
        assertEquals(20f, estimator.sample(connection, world, 1_000, 900));
        assertEquals(8f, estimator.sample(connection, world, 1_004, 1_400));
    }

    @Test
    void backwardObservationsReseedEvenInsideAnUnfinishedWindow() {
        var estimator = new NetworkStatsUtil.ClientTpsEstimator();
        Object connection = new Object();
        Object world = new Object();
        estimator.sample(connection, world, 100, -500);
        assertEquals(4f, estimator.sample(connection, world, 102, 0));
        estimator.sample(connection, world, 105, 200);
        assertEquals(20f, estimator.sample(connection, world, 104, 300));
        assertEquals(6f, estimator.sample(connection, world, 107, 800));
        estimator.sample(connection, world, 109, 1_000);
        assertEquals(20f, estimator.sample(connection, world, 110, 900));
        assertEquals(10f, estimator.sample(connection, world, 115, 1_400));
    }

    @Test
    void tabObservationsUseListenerIdentityNotEquality() {
        var cache = new NetworkStatsUtil.TabCache();
        Object oldListener = new String("server");
        Object newListener = new String("server");
        cache.publishTps(oldListener, oldListener, 12f, 1_000L);
        cache.publishPing(oldListener, oldListener, 45, 1_000L);

        assertEquals(12f, cache.tps(oldListener, 1_001L, 20f));
        assertEquals(45, cache.ping(oldListener, 1_001L));
        assertEquals(20f, cache.tps(newListener, 1_001L, 20f));
        assertEquals(-1, cache.ping(newListener, 1_001L));
        assertEquals(20f, cache.tps(null, 1_001L, 20f));
        assertEquals(-1, cache.ping(null, 1_001L));
    }

    @Test
    void lateOrAbsentSourcesCannotEvictCurrentObservations() {
        var cache = new NetworkStatsUtil.TabCache();
        Object oldListener = new Object();
        Object current = new Object();
        cache.publishTps(current, current, 14f, 1_000L);
        cache.publishPing(current, current, 60, 1_000L);
        cache.publishTps(current, oldListener, 2f, 1_001L);
        cache.publishPing(current, oldListener, 999, 1_001L);
        cache.publishTps(null, oldListener, 3f, 1_002L);
        cache.publishPing(null, null, 0, 1_002L);
        cache.publishTps(current, null, 4f, 1_003L);
        cache.publishPing(null, oldListener, 500, 1_003L);

        assertEquals(14f, cache.tps(current, 1_004L, 20f));
        assertEquals(60, cache.ping(current, 1_004L));
        assertEquals(20f, cache.tps(oldListener, 1_004L, 20f));
        assertEquals(-1, cache.ping(oldListener, 1_004L));
    }

    @Test
    void replacingOneMetricDoesNotAdoptTheOtherFromAnOldListener() {
        var cache = new NetworkStatsUtil.TabCache();
        Object previous = new Object();
        Object current = new Object();
        cache.publishPing(previous, previous, 75, 1_000L);
        cache.publishTps(previous, previous, 10f, 1_000L);
        cache.publishTps(current, current, 16f, 1_100L);

        assertEquals(16f, cache.tps(current, 1_200L, 20f));
        assertEquals(-1, cache.ping(current, 1_200L));
        cache.publishPing(current, current, 0, 1_300L);
        assertEquals(16f, cache.tps(current, 4_100L, 20f));
        assertEquals(20f, cache.tps(current, 4_101L, 20f));
        assertEquals(0, cache.ping(current, 4_300L));
        assertEquals(-1, cache.ping(current, 4_301L));
    }
}
