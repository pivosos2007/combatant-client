/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.effect;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import it.unimi.dsi.fastutil.ints.IntSets;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class StatusEffectTrackerTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void unchangedSyncReusesPublishedSnapshotAndInstances() {
        int id = 981_001;
        StatusEffectTracker.clearEntity(id);
        try {
            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 200, 1, false, true, true),
                    new MobEffectInstance(MobEffects.SPEED, 120, 0, true, false, false)
            ));
            List<MobEffectInstance> first = StatusEffectTracker.get(id);
            assertEquals(2, first.size());
            assertSame(first, StatusEffectTracker.get(id), "get returns the published immutable snapshot");

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 200, 1, false, true, true),
                    new MobEffectInstance(MobEffects.SPEED, 120, 0, true, false, false)
            ));
            List<MobEffectInstance> second = StatusEffectTracker.get(id);
            assertSame(first, second, "equal incoming effects should not rebuild the cached list");
            assertSame(first.get(0), second.get(0));
            assertSame(first.get(1), second.get(1));
            assertThrows(UnsupportedOperationException.class, () -> second.add(first.get(0)));
            assertThrows(UnsupportedOperationException.class, second::clear);
        } finally {
            StatusEffectTracker.clearEntity(id);
        }
    }

    @Test
    void changedEffectFieldsRebuildSnapshot() {
        int id = 981_002;
        StatusEffectTracker.clearEntity(id);
        try {
            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 200, 1, false, true, true)));
            MobEffectInstance base = StatusEffectTracker.get(id).getFirst();

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 199, 1, false, true, true)));
            MobEffectInstance durationChanged = StatusEffectTracker.get(id).getFirst();
            assertNotSame(base, durationChanged);
            assertEquals(199, durationChanged.getDuration());

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 199, 2, false, true, true)));
            MobEffectInstance amplifierChanged = StatusEffectTracker.get(id).getFirst();
            assertNotSame(durationChanged, amplifierChanged);
            assertEquals(2, amplifierChanged.getAmplifier());

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 199, 2, true, true, true)));
            MobEffectInstance ambientChanged = StatusEffectTracker.get(id).getFirst();
            assertNotSame(amplifierChanged, ambientChanged);
            assertTrue(ambientChanged.isAmbient());

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 199, 2, true, false, true)));
            MobEffectInstance visibleChanged = StatusEffectTracker.get(id).getFirst();
            assertNotSame(ambientChanged, visibleChanged);
            assertFalse(visibleChanged.isVisible());

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.STRENGTH, 199, 2, true, false, false)));
            MobEffectInstance iconChanged = StatusEffectTracker.get(id).getFirst();
            assertNotSame(visibleChanged, iconChanged);
            assertFalse(iconChanged.showIcon());

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.SPEED, 199, 2, true, false, false)));
            MobEffectInstance effectChanged = StatusEffectTracker.get(id).getFirst();
            assertNotSame(iconChanged, effectChanged);
            assertEquals(MobEffects.SPEED, effectChanged.getEffect());
        } finally {
            StatusEffectTracker.clearEntity(id);
        }
    }

    @Test
    void emptySyncClearsTrackedSnapshotWithoutInvalidatingOldReaders() {
        int id = 981_004;
        StatusEffectTracker.clearEntity(id);
        try {
            StatusEffectTracker.syncEntity(id, List.of(new MobEffectInstance(MobEffects.SPEED, 100, 0)));
            List<MobEffectInstance> snapshot = StatusEffectTracker.get(id);
            assertFalse(snapshot.isEmpty());

            StatusEffectTracker.syncEntity(id, List.of());
            assertTrue(StatusEffectTracker.get(id).isEmpty());
            assertFalse(snapshot.isEmpty(), "previously returned snapshots stay valid");

            StatusEffectTracker.syncEntity(id, List.of(new MobEffectInstance(MobEffects.SPEED, 100, 0)));
            assertFalse(StatusEffectTracker.get(id).isEmpty());
            StatusEffectTracker.syncEntity(id, null);
            assertTrue(StatusEffectTracker.get(id).isEmpty());
        } finally {
            StatusEffectTracker.clearEntity(id);
        }
    }

    @Test
    void heuristicEntriesSurviveSyncUntilActualEffectArrives() throws Exception {
        int id = 981_003;
        StatusEffectTracker.clearEntity(id);
        try {
            // Seed the private heuristic bookkeeping directly; apply() logs through Minecraft.
            heuristicMap().put(id, new ArrayList<>(List.of(MobEffects.STRENGTH)));
            hideDurationMap().put(id, new ArrayList<>(List.of(MobEffects.STRENGTH)));

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.SPEED, 100, 0, false, true, true)));
            assertEquals(2, StatusEffectTracker.get(id).size());
            assertTrue(StatusEffectTracker.has(id, MobEffects.SPEED));
            assertTrue(StatusEffectTracker.has(id, MobEffects.STRENGTH));
            assertTrue(StatusEffectTracker.isHeuristic(id, MobEffects.STRENGTH));
            assertTrue(StatusEffectTracker.shouldHideDuration(id, MobEffects.STRENGTH));

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.SPEED, 100, 0, false, true, true)));
            assertEquals(2, StatusEffectTracker.get(id).size());
            assertTrue(StatusEffectTracker.isHeuristic(id, MobEffects.STRENGTH));

            StatusEffectTracker.syncEntity(id, List.of(
                    new MobEffectInstance(MobEffects.SPEED, 100, 0, false, true, true),
                    new MobEffectInstance(MobEffects.STRENGTH, 80, 0, false, true, true)));
            assertEquals(2, StatusEffectTracker.get(id).size());
            assertFalse(StatusEffectTracker.isHeuristic(id, MobEffects.STRENGTH));
            assertFalse(StatusEffectTracker.shouldHideDuration(id, MobEffects.STRENGTH));
            for (MobEffectInstance inst : StatusEffectTracker.get(id)) {
                if (inst.getEffect().equals(MobEffects.STRENGTH)) {
                    assertEquals(80, inst.getDuration());
                }
            }
        } finally {
            StatusEffectTracker.clearEntity(id);
        }
    }

    @Test
    void pruneMissingPrimitiveIntSetRetainsAliveAndClearsAbsentIncludingHeuristics() throws Exception {
        int alive = 981_101;
        int removed = 981_102;
        StatusEffectTracker.clearEntity(alive);
        StatusEffectTracker.clearEntity(removed);
        try {
            StatusEffectTracker.syncEntity(alive, List.of(new MobEffectInstance(MobEffects.SPEED, 100, 0)));
            StatusEffectTracker.syncEntity(removed, List.of(new MobEffectInstance(MobEffects.STRENGTH, 100, 0)));
            heuristicMap().put(removed, new ArrayList<>(List.of(MobEffects.STRENGTH)));
            hideDurationMap().put(removed, new ArrayList<>(List.of(MobEffects.STRENGTH)));

            IntOpenHashSet aliveIds = new IntOpenHashSet();
            aliveIds.add(alive);
            StatusEffectTracker.pruneMissing(aliveIds);

            assertTrue(StatusEffectTracker.has(alive, MobEffects.SPEED));
            assertFalse(StatusEffectTracker.has(removed, MobEffects.STRENGTH));
            assertFalse(StatusEffectTracker.isHeuristic(removed, MobEffects.STRENGTH));
            assertFalse(StatusEffectTracker.shouldHideDuration(removed, MobEffects.STRENGTH));

            StatusEffectTracker.pruneMissing(IntSets.EMPTY_SET);
            assertTrue(StatusEffectTracker.get(alive).isEmpty());
        } finally {
            StatusEffectTracker.clearEntity(alive);
            StatusEffectTracker.clearEntity(removed);
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, List<Holder<MobEffect>>> heuristicMap() throws Exception {
        Field field = StatusEffectTracker.class.getDeclaredField("HEURISTIC");
        field.setAccessible(true);
        return (Map<Integer, List<Holder<MobEffect>>>) field.get(null);
    }

    @SuppressWarnings("unchecked")
    private static Map<Integer, List<Holder<MobEffect>>> hideDurationMap() throws Exception {
        Field field = StatusEffectTracker.class.getDeclaredField("HEURISTIC_HIDE_DURATION");
        field.setAccessible(true);
        return (Map<Integer, List<Holder<MobEffect>>>) field.get(null);
    }
}
