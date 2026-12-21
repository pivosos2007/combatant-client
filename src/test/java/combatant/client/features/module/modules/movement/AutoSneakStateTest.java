/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.events.EventHandler;
import combatant.client.events.impl.MovementInputEvent;
import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AutoSneakStateTest {
    private static final Input IDLE = new Input(false, false, false, false, false, false, false);
    private static final Input MOVING = new Input(true, false, true, false, true, false, true);
    private static final Input MANUAL_SHIFT = new Input(true, false, false, false, false, true, false);

    @Test
    void inputModeAppliesSneakThroughMovementEventAndReleasesOnNextTick() {
        assertTrue(AutoSneak.eventRequestsSneak(AutoSneak.Mode.INPUT, true, true));
        Input pressed = AutoSneakState.withSneak(IDLE, true);
        assertTrue(pressed.shift());

        assertFalse(AutoSneak.eventRequestsSneak(AutoSneak.Mode.INPUT, false, true));
        Input released = AutoSneakState.withSneak(IDLE, false);
        assertSame(IDLE, released);
        assertFalse(released.shift());
    }

    @Test
    void packetModeAppliesSneakToLocalInputWithoutChangingEventContract() {
        assertFalse(AutoSneak.eventRequestsSneak(AutoSneak.Mode.PACKET, true, true));
        Input pressed = AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, IDLE);
        assertTrue(pressed.shift());
        assertEquals(IDLE.forward(), pressed.forward());
        assertEquals(IDLE.backward(), pressed.backward());
        assertEquals(IDLE.left(), pressed.left());
        assertEquals(IDLE.right(), pressed.right());
        assertEquals(IDLE.jump(), pressed.jump());
        assertEquals(IDLE.sprint(), pressed.sprint());

        Input moving = AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, MOVING);
        assertTrue(moving.shift());
        assertEquals(MOVING.forward(), moving.forward());
        assertEquals(MOVING.left(), moving.left());
        assertEquals(MOVING.jump(), moving.jump());
        assertEquals(MOVING.sprint(), moving.sprint());

        Input released = AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, false, true, IDLE);
        assertSame(IDLE, released);
        assertFalse(released.shift());
    }

    @Test
    void localStateIsForcedWhileStandingStillInBothModes() {
        boolean eventSneak = AutoSneak.eventRequestsSneak(AutoSneak.Mode.INPUT, true, true);
        assertTrue(AutoSneakState.withSneak(IDLE, eventSneak).shift());

        assertTrue(AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, IDLE).shift());
    }

    @Test
    void manualShiftIsNeverRemovedOnDisableOrModeSwitch() {
        assertSame(MANUAL_SHIFT, AutoSneakState.withSneak(MANUAL_SHIFT, false));
        assertSame(MANUAL_SHIFT, AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, false, true, MANUAL_SHIFT));
        assertSame(MANUAL_SHIFT, AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, MANUAL_SHIFT));

        boolean inputEvent = AutoSneak.eventRequestsSneak(AutoSneak.Mode.INPUT, true, true);
        assertTrue(AutoSneakState.withSneak(MANUAL_SHIFT, inputEvent).shift());
        assertTrue(AutoSneakState.withSneak(MANUAL_SHIFT, false).shift());
    }

    @Test
    void modeSwitchKeepsSneakThroughTheMatchingPathOnly() {
        Input fromInput = AutoSneakState.withSneak(IDLE, AutoSneak.eventRequestsSneak(AutoSneak.Mode.INPUT, true, true));
        assertTrue(fromInput.shift());

        Input fromPacket = AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, IDLE);
        assertTrue(fromPacket.shift());

        assertSame(IDLE, AutoSneak.applyEffectiveInput(AutoSneak.Mode.INPUT, true, true, IDLE));
    }

    @Test
    void alternativeMovementStatesDoNotForceSneak() {
        assertTrue(AutoSneakState.canForceSneak(false, false, false, false, false, false));
        assertFalse(AutoSneakState.canForceSneak(true, false, false, false, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, true, false, false, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, true, false, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, false, true, false, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, false, false, true, false));
        assertFalse(AutoSneakState.canForceSneak(false, false, false, false, false, true));
        assertFalse(AutoSneak.eventRequestsSneak(AutoSneak.Mode.INPUT, true, false));
        assertSame(IDLE, AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, false, IDLE));
    }

    @Test
    void automaticSneakRequiresPhysicalAndPreOverrideShiftToBeAbsent() {
        Input forced = AutoSneakState.withSneak(MOVING, true);
        assertTrue(forced.shift());
        assertTrue(AutoSneakState.addsAutomaticSneak(MOVING, MOVING, forced));
        assertFalse(AutoSneakState.addsAutomaticSneak(MANUAL_SHIFT, MOVING, forced));
        assertFalse(AutoSneakState.addsAutomaticSneak(MOVING, forced, forced));
        assertFalse(AutoSneakState.addsAutomaticSneak(null, MOVING, forced));
    }

    @Test
    void persistedModeSettingIdsStayStable() {
        assertEquals("input", AutoSneak.Mode.INPUT.id());
        assertEquals("packet", AutoSneak.Mode.PACKET.id());

        AutoSneak module = new AutoSneak();
        assertNotNull(module.getConfigValue("autoSneakMode"));
        assertTrue(module.getSettingDefs().stream().anyMatch(def -> "mode".equals(def.id())));
    }

    @Test
    void sneakReachesTheServerThroughVanillaInputSyncInsteadOfAPacketRewrite() {
        for (Method method : AutoSneak.class.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(EventHandler.class)) continue;
            assertEquals(1, method.getParameterCount());
            assertEquals(MovementInputEvent.class, method.getParameterTypes()[0]);
        }
    }
}
