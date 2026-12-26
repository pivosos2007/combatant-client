/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.automation.actions.MovementKeys;
import combatant.client.events.impl.MovementInputEvent;
import combatant.client.events.impl.WorldChangeEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SprintSneakInputTest {

    private static final Input IDLE = new Input(false, false, false, false, false, false, false);
    private static final Input FORWARD_SPRINT = new Input(true, false, false, false, false, false, true);
    private static final Input MANUAL_SNEAK_SPRINT = new Input(true, false, false, false, false, true, true);
    private static final Input SNEAKING = new Input(false, false, false, false, false, true, false);

    @Test
    void sharedInputRulesRejectSprintWhileSneakingOrUsingItem() {
        assertTrue(MovementInputRules.canSprint(false, false));
        assertFalse(MovementInputRules.canSprint(true, false));
        assertFalse(MovementInputRules.canSprint(false, true));
        assertFalse(MovementInputRules.canSprint(true, true));

        MovementInputEvent event = new MovementInputEvent(MANUAL_SNEAK_SPRINT);
        MovementInputRules.clearSprintWhenSneaking(event);
        assertTrue(event.isSneak());
        assertFalse(event.isSprint());
        assertTrue(event.isForward());

        MovementInputEvent notSneaking = new MovementInputEvent(FORWARD_SPRINT);
        MovementInputRules.clearSprintWhenSneaking(notSneaking);
        assertTrue(notSneaking.isSprint(), "sprint without sneak stays unchanged");
    }

    @Test
    void cameraRotationIsGcdAlignedAndAvoidsKnownHeuristics() {
        double gcd = 0.15;
        float[] large = MovementInputRules.normalizeCameraRotation(0.0f, 0.0f, 45.0f, 0.0f, gcd);
        float deltaYaw = Mth.wrapDegrees(large[0]);
        float deltaPitch = large[1];
        assertEquals(0.0, Math.IEEEremainder(deltaYaw, 0.15), 2.0e-3,
                "yaw delta must stay on the mouse GCD grid");
        assertTrue(Math.abs(Math.IEEEremainder(deltaYaw, 0.5f)) > 0.01f,
                "yaw delta must not land exactly on a 0.5 degree multiple");
        assertEquals(0.15f, deltaPitch, 1.0e-4f,
                "large horizontal snaps must carry a non-zero GCD pitch delta");

        float[] small = MovementInputRules.normalizeCameraRotation(0.0f, 0.0f, 0.2f, 0.0f, gcd);
        assertEquals(0.15f, small[0], 1.0e-4f);
        assertEquals(0.0f, small[1], 1.0e-4f);

        float[] wrapped = MovementInputRules.normalizeCameraRotation(179.0f, 0.0f, -179.0f, 0.0f, gcd);
        assertEquals(0.0, Math.IEEEremainder(wrapped[0] - 179.0f, 0.15), 2.0e-3,
                "short wrapped turns must still be GCD aligned");
        assertTrue(Mth.wrapDegrees(wrapped[0] - (-179.0f)) > -0.2f
                        && Mth.wrapDegrees(wrapped[0] - (-179.0f)) < 0.2f,
                "aligned yaw must stay within one GCD step of the requested yaw");

        float[] noGcd = MovementInputRules.normalizeCameraRotation(10.0f, 5.0f, 30.0f, 20.0f, 0.0);
        assertEquals(30.0f, noGcd[0], 1.0e-4f);
        assertEquals(20.0f, noGcd[1], 1.0e-4f);

        float[] nonFinite = MovementInputRules.normalizeCameraRotation(
                Float.NaN, Float.NaN, Float.POSITIVE_INFINITY, Float.NaN, gcd);
        assertTrue(Float.isFinite(nonFinite[0]));
        assertTrue(Float.isFinite(nonFinite[1]));
    }

    @Test
    void sprintSuppressionCoversCrouchAndCrawlStates() {
        assertTrue(Sprint.shouldSuppressSprintForSneak(true, true));
        assertFalse(Sprint.shouldSuppressSprintForSneak(true, false));
        assertFalse(Sprint.shouldSuppressSprintForSneak(false, true));

        assertTrue(Sprint.isSneakingState(true, false, false));
        assertTrue(Sprint.isSneakingState(false, true, false));
        assertTrue(Sprint.isSneakingState(false, false, true));
        assertFalse(Sprint.isSneakingState(false, false, false));
    }

    @Test
    void sprintControlExposesSneakSuppressionToSharedSprintController() throws Exception {
        Sprint sprint = new Sprint();
        try {
            Field eventSneak = Sprint.class.getDeclaredField("eventSneak");
            eventSneak.setAccessible(true);
            eventSneak.setBoolean(sprint, true);
            assertTrue(sprint.shouldSuppressExternalVulcanSprintForControl());
        } finally {
            sprint.toggleBind().detach();
        }
    }

    @Test
    void sprintWorldChangeClearsVulcanGuardState() throws Exception {
        Sprint sprint = new Sprint();
        try {
            setInt(sprint, "vulcanSprintSuppressTicks", 4);
            setInt(sprint, "vulcanSprintDirectionTicks", 3);
            setInt(sprint, "vulcanSprintJumpGraceTicks", 2);
            setInt(sprint, "vulcanExternalSprintSuppressTicks", 5);
            setDouble(sprint, "vulcanSprintABuffer", 2.5);
            Field eventSneak = Sprint.class.getDeclaredField("eventSneak");
            eventSneak.setAccessible(true);
            eventSneak.setBoolean(sprint, true);

            Method onWorldChange = Sprint.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
            onWorldChange.setAccessible(true);
            onWorldChange.invoke(sprint, new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));

            assertEquals(0, intField(sprint, "vulcanSprintSuppressTicks"));
            assertEquals(0, intField(sprint, "vulcanSprintDirectionTicks"));
            assertEquals(0, intField(sprint, "vulcanSprintJumpGraceTicks"));
            assertEquals(0, intField(sprint, "vulcanExternalSprintSuppressTicks"));
            assertEquals(0.0, doubleField(sprint, "vulcanSprintABuffer"), 1e-9);
            assertFalse(eventSneak.getBoolean(sprint));
        } finally {
            sprint.toggleBind().detach();
        }
    }

    @Test
    void autoSneakEventAndLocalOverrideStripConflictingSprint() {
        MovementInputEvent event = new MovementInputEvent(FORWARD_SPRINT);
        AutoSneak.applyForcedEventSneak(event);
        assertTrue(event.isSneak());
        assertFalse(event.isSprint());
        assertTrue(event.isForward());

        Input packetInput = AutoSneak.applyLocalOverride(
                AutoSneak.Mode.PACKET, true, true, FORWARD_SPRINT);
        assertTrue(packetInput.shift());
        assertFalse(packetInput.sprint());
        assertTrue(packetInput.forward());

        Input inputMode = AutoSneak.applyLocalOverride(
                AutoSneak.Mode.INPUT, true, true, FORWARD_SPRINT);
        assertSame(FORWARD_SPRINT, inputMode, "INPUT mode must keep using the event path");

        assertSame(MANUAL_SNEAK_SPRINT, AutoSneak.applyLocalOverride(
                        AutoSneak.Mode.PACKET, true, true, MANUAL_SNEAK_SPRINT),
                "manual shift already present keeps the input untouched");
        assertSame(FORWARD_SPRINT, AutoSneak.applyLocalOverride(
                        AutoSneak.Mode.PACKET, false, true, FORWARD_SPRINT),
                "disabled AutoSneak must not alter sprint");
        assertSame(FORWARD_SPRINT, AutoSneak.applyLocalOverride(
                        AutoSneak.Mode.PACKET, true, false, FORWARD_SPRINT),
                "blocked AutoSneak must not alter sprint");
        assertEquals(FORWARD_SPRINT, AutoSneak.applyEffectiveInput(
                        AutoSneak.Mode.INPUT, true, true, FORWARD_SPRINT),
                "existing pure event helper contract stays stable");
    }

    @Test
    void safeWalkForcedSneakDropsSprintInput() {
        MovementInputEvent event = new MovementInputEvent(FORWARD_SPRINT);
        SafeWalk.applySafeSneak(event);
        assertTrue(event.isSneak());
        assertFalse(event.isSprint());
        assertTrue(event.isForward());

        MovementInputEvent sleeping = new MovementInputEvent(SNEAKING);
        SafeWalk.applySafeSneak(sleeping);
        assertTrue(sleeping.isSneak());
        assertFalse(sleeping.isSprint());
    }

    @Test
    void autoWalkSprintDependsOnHeadingAndSlowStates() {
        assertTrue(AutoWalk.canAutoSprint(AutoWalk.Heading.FORWARD, true, false, false));
        assertFalse(AutoWalk.canAutoSprint(AutoWalk.Heading.FORWARD, false, false, false));
        assertFalse(AutoWalk.canAutoSprint(AutoWalk.Heading.BACKWARD, true, false, false));
        assertFalse(AutoWalk.canAutoSprint(AutoWalk.Heading.FORWARD, true, true, false));
        assertFalse(AutoWalk.canAutoSprint(AutoWalk.Heading.FORWARD, true, false, true));
    }

    @Test
    void targetStrafeSprintRequiresForwardWithoutSneakOrSprintBlock() {
        assertTrue(TargetStrafe.shouldSprintForMovement(MovementKeys.FORWARD, false, false));
        assertTrue(TargetStrafe.shouldSprintForMovement(
                MovementKeys.FORWARD | MovementKeys.LEFT, false, false));
        assertFalse(TargetStrafe.shouldSprintForMovement(MovementKeys.LEFT, false, false));
        assertFalse(TargetStrafe.shouldSprintForMovement(MovementKeys.FORWARD, true, false));
        assertFalse(TargetStrafe.shouldSprintForMovement(MovementKeys.FORWARD, false, true));
        assertFalse(TargetStrafe.shouldSprintForMovement(MovementKeys.FORWARD, true, true));
    }

    private static void setInt(Object target, String name, int value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setInt(target, value);
    }

    private static void setDouble(Object target, String name, double value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.setDouble(target, value);
    }

    private static int intField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(target);
    }

    private static double doubleField(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.getDouble(target);
    }
}
