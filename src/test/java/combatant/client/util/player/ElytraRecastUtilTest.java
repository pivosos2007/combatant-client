/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player;

import combatant.client.events.impl.MovementInputEvent;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Input;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class ElytraRecastUtilTest {
    private static final Input IDLE = new Input(false, false, false, false, false, false, false);

    @Test
    void recastCannotFollowPlayerAcrossWorldOrRespawn() {
        Object player = new Object();
        Object level = new Object();
        assertTrue(ElytraRecastUtil.sameSession(player, level, player, level));
        assertFalse(ElytraRecastUtil.sameSession(player, level, player, new Object()));
        assertFalse(ElytraRecastUtil.sameSession(player, level, new Object(), level));
        assertFalse(ElytraRecastUtil.sameSession(player, level, null, null));
    }

    @Test
    void allowsRecastWhenMayflyEnabledAndNotCreativeFlyingButRejectsWhileFlying() {
        Abilities mayflyGrounded = new Abilities();
        mayflyGrounded.mayfly = true;
        mayflyGrounded.flying = false;
        assertTrue(ElytraRecastUtil.allowsFlightAbilities(mayflyGrounded));

        Abilities creativeFlying = new Abilities();
        creativeFlying.mayfly = true;
        creativeFlying.flying = true;
        assertFalse(ElytraRecastUtil.allowsFlightAbilities(creativeFlying));

        Abilities survival = new Abilities();
        survival.mayfly = false;
        survival.flying = false;
        assertTrue(ElytraRecastUtil.allowsFlightAbilities(survival));

        Abilities forcedFlight = new Abilities();
        forcedFlight.mayfly = false;
        forcedFlight.flying = true;
        assertFalse(ElytraRecastUtil.allowsFlightAbilities(forcedFlight));

        assertFalse(ElytraRecastUtil.allowsFlightAbilities(null));
        assertEquals(ElytraRecastUtil.Mode.GRIM, ElytraRecastUtil.Mode.from("grim"));
        assertEquals(ElytraRecastUtil.Mode.NORMAL, ElytraRecastUtil.Mode.from("normal"));
    }

    @Test
    void heldJumpGetsOneFreshEdgeAndDoesNotRepressDuringCooldown() {
        var sequence = new ElytraRecastUtil.JumpSequence(ElytraRecastUtil.Mode.NORMAL, true, false, 0);
        var held = new MovementInputEvent(new Input(false, false, false, false, true, false, false));
        sequence.apply(held, 20);
        assertFalse(held.isJump());
        sequence.apply(held, 20);
        assertFalse(held.isJump());
        sequence.apply(held, 21);
        assertTrue(held.isJump());
        var released = new MovementInputEvent(IDLE);
        sequence.apply(released, 22);
        assertFalse(released.isJump());
        assertFalse(sequence.finished(22));
        assertTrue(sequence.finished(26));
    }

    @Test
    void delayCountsInputTicksAndWalkNeverOverridesBackOrPersistsAfterPress() {
        var sequence = new ElytraRecastUtil.JumpSequence(ElytraRecastUtil.Mode.GRIM, false, true, 2);
        var backing = new MovementInputEvent(new Input(false, true, false, false, true, false, false));
        sequence.apply(backing, 10);
        assertFalse(backing.isJump());
        assertFalse(backing.isForward());
        var waiting = new MovementInputEvent(IDLE);
        sequence.apply(waiting, 11);
        assertTrue(waiting.isForward());
        assertFalse(waiting.isJump());
        var press = new MovementInputEvent(IDLE);
        sequence.apply(press, 12);
        assertTrue(press.isJump());
        var next = new MovementInputEvent(IDLE);
        sequence.apply(next, 13);
        assertFalse(next.isForward());
        assertFalse(next.isJump());
    }

    @Test
    void grimRequiresFiniteDescentAndOneReleaseTickBeforePress() {
        for (double y : new double[]{0.0, 0.1, Double.NaN, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY}) {
            assertFalse(ElytraRecastUtil.isDescending(y));
        }
        assertTrue(ElytraRecastUtil.isDescending(-0.01));
        var sequence = new ElytraRecastUtil.JumpSequence(ElytraRecastUtil.Mode.GRIM, true, false, 0);
        assertFalse(sequence.apply(null, 9));
        for (int tick : new int[]{10, 10, 11, 11, 12, 13}) {
            var input = new MovementInputEvent(IDLE);
            assertEquals(tick <= 11, sequence.apply(input, tick));
            assertEquals(tick == 11, input.isJump());
            assertFalse(sequence.finished(tick));
        }
        assertTrue(sequence.finished(14));
    }

    @Test
    void normalCanPressImmediatelyButGrimWaitsForARelease() {
        var normal = new ElytraRecastUtil.JumpSequence(ElytraRecastUtil.Mode.NORMAL, false, false, 0);
        var grim = new ElytraRecastUtil.JumpSequence(ElytraRecastUtil.Mode.GRIM, false, false, 0);
        var input = new MovementInputEvent(IDLE);
        normal.apply(input, 1);
        assertTrue(input.isJump());
        grim.apply(input, 1);
        assertFalse(input.isJump());
        grim.apply(input, 2);
        assertTrue(input.isJump());
    }
}
