/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat.autocrystal;

import combatant.client.config.values.ActionBind;
import combatant.client.config.values.ModeValue;
import combatant.client.features.module.modules.combat.AutoCrystal;
import combatant.client.runtime.ClientRuntime;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.combat.CombatRotationModeUtil;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoCrystalRotationGuardTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntime.markActive("AutoCrystalRotationGuardTest setup");
    }

    @Test
    void repeatedAbsoluteYawDeltaBeforePlacementWouldFlag() {
        AutoCrystalRotationGuard guard = new AutoCrystalRotationGuard();
        guard.reset(0.0f);
        guard.noteRotation(10.0f);
        guard.notePlacement();
        assertEquals(10.0f, guard.lastPlacedDeltaYawAbs(), 0.0f);
        assertFalse(guard.rotatedSincePlace());

        // Camera reset and re-aim repeat the same absolute yaw delta of 10 degrees.
        guard.noteRotation(0.0f);
        guard.noteRotation(10.0f);
        assertTrue(guard.rotatedSincePlace());
        assertTrue(guard.wouldFlagPlacement());
        assertEquals(10.0f, guard.lastRotationDeltaYawAbs(), 0.0f);
    }

    @Test
    void differentOrSmallDeltaNeverFlags() {
        AutoCrystalRotationGuard guard = new AutoCrystalRotationGuard();
        guard.reset(0.0f);
        guard.noteRotation(10.0f);
        guard.notePlacement();

        guard.noteRotation(25.0f);
        assertFalse(guard.wouldFlagPlacement());
        guard.notePlacement();
        assertEquals(15.0f, guard.lastPlacedDeltaYawAbs(), 0.0f);

        guard.noteRotation(25.0f + 2.0f);
        assertFalse(guard.wouldFlagPlacement(), "deltas at or below 2 degrees are below Grim's threshold");
    }

    @Test
    void epsilonBoundaryAndNonFiniteValuesAreHandled() {
        AutoCrystalRotationGuard guard = new AutoCrystalRotationGuard();
        guard.reset(0.0f);
        guard.noteRotation(10.0f);
        guard.notePlacement();
        guard.noteRotation(20.00005f);
        assertTrue(guard.wouldFlagPlacement());
        guard.noteRotation(30.001f);
        assertFalse(guard.wouldFlagPlacement());
        guard.noteRotation(40.00102f);
        assertTrue(guard.wouldFlagPlacement());
        assertFalse(guard.wouldFlagRotationDelta(Float.NaN));
        assertFalse(guard.wouldFlagRotationDelta(2.0f));
        assertFalse(guard.wouldFlagRotationDelta(3.0f));
        assertTrue(guard.wouldFlagRotationDelta(10.0f));
    }

    @Test
    void placementWithoutPrecedingRotationKeepsStoredDelta() {
        AutoCrystalRotationGuard guard = new AutoCrystalRotationGuard();
        guard.reset(0.0f);
        guard.noteRotation(10.0f);
        guard.notePlacement();
        guard.notePlacement();
        assertEquals(10.0f, guard.lastPlacedDeltaYawAbs(), 0.0f);
        guard.noteRotation(10.0f);
        guard.notePlacement();
        assertEquals(0.0f, guard.lastPlacedDeltaYawAbs(), 0.0f);
    }

    @Test
    void referenceSyncKeepsPlacedDeltaAndWrapUsesShortestYawDelta() {
        AutoCrystalRotationGuard guard = new AutoCrystalRotationGuard();
        guard.reset(0.0f);
        guard.noteRotation(10.0f);
        guard.notePlacement();
        guard.synchronizeReference(350.0f);
        guard.noteRotation(10.0f);
        assertEquals(20.0f, guard.lastRotationDeltaYawAbs(), 1.0E-4f);
        assertEquals(2.0f, AutoCrystalRotationGuard.yawDeltaAbs(179.0f, -179.0f), 1.0E-4f);
        assertEquals(2.0f, AutoCrystalRotationGuard.yawDeltaAbs(-179.0f, 179.0f), 1.0E-4f);
        assertEquals(20.0f, AutoCrystalRotationGuard.yawDeltaAbs(350.0f, 10.0f), 1.0E-4f);
        assertEquals(0.0f, AutoCrystalRotationGuard.yawDeltaAbs(Float.NaN, 10.0f), 0.0f);
        assertEquals(10.0f, guard.lastPlacedDeltaYawAbs(), 0.0f);
    }

    @Test
    void faceAlternativesStayOnClickedFaceAndVaryYaw() {
        BlockPos[] positions = {new BlockPos(0, 64, 0), new BlockPos(-7, 12, 33)};
        Vec3 eye = new Vec3(0.5, 67.0, 3.5);
        for (BlockPos pos : positions) {
            for (Direction face : Direction.values()) {
                List<Vec3> aims = AutoCrystalInteractionUtil.alternativeFaceAims(
                        pos, face, Vec3.atCenterOf(pos).add(0.5, 0.5, 0.5));
                assertFalse(aims.isEmpty(), "expected face aim alternatives for " + face);
                List<Float> yaws = new ArrayList<>();
                for (Vec3 aim : aims) {
                    assertTrue(AutoCrystalInteractionUtil.isValidHitVecOnFace(pos, face, aim),
                            "aim must stay on the clicked face: " + aim);
                    float yaw = Rotation.lookingAt(aim, eye).yaw();
                    assertTrue(Float.isFinite(yaw));
                    boolean distinct = yaws.stream().allMatch(existing -> Math.abs(existing - yaw) > 0.01f);
                    if (distinct) yaws.add(yaw);
                }
                assertTrue(yaws.size() >= 4, "expected several distinct yaws for face " + face);
            }
        }
        assertTrue(AutoCrystalInteractionUtil.alternativeFaceAims(null, Direction.UP, Vec3.ZERO).isEmpty());
        assertTrue(AutoCrystalInteractionUtil.alternativeFaceAims(BlockPos.ZERO, Direction.UP, null).isEmpty());
        assertTrue(AutoCrystalInteractionUtil.alternativeFaceAims(
                BlockPos.ZERO, Direction.UP, new Vec3(Double.NaN, 0, 0)).isEmpty());
    }

    @Test
    void moduleDefaultIsStrictAndPlacementGuardIsWired() throws Exception {
        AutoCrystal module = new AutoCrystal();
        try {
            Method isStrictMode = AutoCrystal.class.getDeclaredMethod("isStrictMode");
            isStrictMode.setAccessible(true);
            assertTrue((boolean) isStrictMode.invoke(module), "Grim-safe strict mode must be the default");

            Field guardField = AutoCrystal.class.getDeclaredField("rotationGuard");
            guardField.setAccessible(true);
            AutoCrystalRotationGuard guard = (AutoCrystalRotationGuard) guardField.get(module);
            Field intervalField = AutoCrystal.class.getDeclaredField("interval");
            intervalField.setAccessible(true);
            Field observedField = AutoCrystal.class.getDeclaredField("lastObservedBlockUseInterval");
            observedField.setAccessible(true);
            Field entityField = AutoCrystal.class.getDeclaredField("lastObservedEntityActionInterval");
            entityField.setAccessible(true);
            Method blocked = AutoCrystal.class.getDeclaredMethod("placementSequenceBlocked");
            blocked.setAccessible(true);

            intervalField.setInt(module, 7);
            observedField.setInt(module, 7);
            assertTrue((boolean) blocked.invoke(module), "second block use in one tick must be blocked");
            observedField.setInt(module, 6);
            entityField.setInt(module, 7);
            assertTrue((boolean) blocked.invoke(module), "block use after an entity action must wait for the next tick");
            entityField.setInt(module, -1);
            assertFalse((boolean) blocked.invoke(module));

            guard.reset(0.0f);
            guard.noteRotation(10.0f);
            guard.notePlacement();
            guard.noteRotation(0.0f);
            guard.noteRotation(10.0f);
            assertTrue((boolean) blocked.invoke(module), "repeated rotation delta placement must be deferred");
            guard.noteRotation(25.0f);
            assertFalse((boolean) blocked.invoke(module));

            ModeValue attackMode = null;
            for (var value : module.getConfigValues()) {
                if (value instanceof ModeValue mode && "autocrystalAttackMode".equals(mode.getName())) {
                    attackMode = mode;
                    break;
                }
            }
            assertTrue(attackMode != null);
            assertEquals(CombatRotationModeUtil.MODE_ROTATIONS, attackMode.get());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    private static void detachModule(AutoCrystal module) {
        module.toggleBind().detach();
        for (ActionBind bind : module.getActionBinds()) {
            bind.detach();
        }
    }
}
