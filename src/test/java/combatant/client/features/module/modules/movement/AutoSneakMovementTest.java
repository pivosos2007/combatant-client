/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class AutoSneakMovementTest {
    private static final float SNEAKING_SPEED = 0.3F;
    private static final Input IDLE = new Input(false, false, false, false, false, false, false);
    private static final Input FORWARD = new Input(true, false, false, false, false, false, false);
    private static final Input FORWARD_LEFT = new Input(true, false, true, false, false, false, false);
    private static final Input FORWARD_SHIFT = new Input(true, false, false, false, false, true, false);

    private static Vec2 vanillaModifyInput(Vec2 input, boolean movingSlowly, boolean usingItem, float itemUseFactor) {
        Vec2 modified = input.scale(0.98F);
        if (usingItem) modified = modified.scale(itemUseFactor);
        if (movingSlowly) modified = modified.scale(SNEAKING_SPEED);
        float length = modified.length();
        if (length <= 0.0F) return modified;
        Vec2 direction = modified.scale(1.0F / length);
        float absX = Math.abs(direction.x);
        float absY = Math.abs(direction.y);
        float tan = absY > absX ? absX / absY : absY / absX;
        float distanceToUnitSquare = (float) Math.sqrt(1.0D + tan * tan);
        float modifiedLength = Math.min(length * distanceToUnitSquare, 1.0F);
        return direction.scale(modifiedLength);
    }

    private static Vec2 simulate(Vec2 raw,
                                 Input physical,
                                 AutoSneak.Mode mode,
                                 boolean enabled,
                                 boolean allowed,
                                 boolean canStand,
                                 boolean visuallyCrawling,
                                 boolean usingItem,
                                 float itemUseFactor) {
        Input effective;
        boolean automaticPacketSneak;
        if (mode == AutoSneak.Mode.INPUT) {
            effective = AutoSneakState.withSneak(physical, AutoSneak.eventRequestsSneak(mode, enabled, allowed));
            automaticPacketSneak = false;
        } else {
            effective = AutoSneak.applyEffectiveInput(mode, enabled, allowed, physical);
            automaticPacketSneak = AutoSneakState.addsAutomaticSneak(physical, physical, effective);
        }
        boolean crouching = (effective.shift() || !canStand) && !visuallyCrawling;
        boolean movingSlowly = crouching || visuallyCrawling;
        boolean slowdown = AutoSneakState.shouldApplySneakSlowdown(
                movingSlowly,
                automaticPacketSneak,
                crouching,
                visuallyCrawling,
                canStand
        );
        return vanillaModifyInput(raw, slowdown, usingItem, itemUseFactor);
    }

    private static void assertVectorEquals(Vec2 expected, Vec2 actual) {
        assertEquals(expected.x, actual.x, 1.0E-6F);
        assertEquals(expected.y, actual.y, 1.0E-6F);
    }

    @Test
    void packetAutomaticSneakKeepsDisabledMovementVectorOnStraightAndDiagonalInput() {
        Vec2 straight = new Vec2(0.0F, 1.0F);
        Vec2 diagonal = new Vec2(-1.0F, 1.0F).normalized();
        for (Input physical : new Input[]{FORWARD, FORWARD_LEFT}) {
            Vec2 raw = physical == FORWARD ? straight : diagonal;
            Input effective = AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, physical);
            assertTrue(effective.shift(), "PACKET must keep the local crouch/server shift state");
            Vec2 disabled = simulate(raw, physical, AutoSneak.Mode.PACKET, false, true, true, false, false, 1.0F);
            Vec2 packet = simulate(raw, physical, AutoSneak.Mode.PACKET, true, true, true, false, false, 1.0F);
            Vec2 oldSlow = vanillaModifyInput(raw, true, false, 1.0F);

            assertVectorEquals(disabled, packet);
            assertNotEquals(disabled.length(), oldSlow.length(),
                    "vanilla sneak slowdown must be the regression being removed");
        }
    }

    @Test
    void manualShiftAndInputModeKeepVanillaSneakSlowdown() {
        Vec2 raw = new Vec2(0.0F, 1.0F);
        Vec2 disabledShift = simulate(raw, FORWARD_SHIFT, AutoSneak.Mode.PACKET, false, true, true, false, false, 1.0F);
        Vec2 manualShiftPacket = simulate(raw, FORWARD_SHIFT, AutoSneak.Mode.PACKET, true, true, true, false, false, 1.0F);
        Vec2 inputAuto = simulate(raw, FORWARD, AutoSneak.Mode.INPUT, true, true, true, false, false, 1.0F);
        Vec2 inputAutoManualShift = simulate(raw, FORWARD_SHIFT, AutoSneak.Mode.INPUT, true, true, true, false, false, 1.0F);
        Vec2 disabledNoShift = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, false, true, true, false, false, 1.0F);

        assertVectorEquals(disabledShift, manualShiftPacket);
        assertVectorEquals(disabledShift, inputAuto);
        assertVectorEquals(disabledShift, inputAutoManualShift);
        assertTrue(inputAuto.length() < disabledNoShift.length());
    }

    @Test
    void itemUseAndEnvironmentConstraintsRemainApplied() {
        Vec2 raw = new Vec2(0.0F, 1.0F);
        Vec2 disabledItem = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, false, true, true, false, true, 0.5F);
        Vec2 packetItem = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, true, true, true, false, true, 0.5F);
        Vec2 packetNoItem = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, true, true, true, false, false, 1.0F);
        assertVectorEquals(disabledItem, packetItem);
        assertNotEquals(packetNoItem.length(), packetItem.length());

        Vec2 disabledCeiling = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, false, true, false, false, false, 1.0F);
        Vec2 packetCeiling = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, true, true, false, false, false, 1.0F);
        Vec2 disabledCrawl = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, false, true, false, true, false, 1.0F);
        Vec2 packetCrawl = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, true, true, false, true, false, 1.0F);
        assertVectorEquals(disabledCeiling, packetCeiling);
        assertVectorEquals(disabledCrawl, packetCrawl);
        assertTrue(packetCeiling.length() < packetNoItem.length());
    }

    @Test
    void modeSwitchDisableAndHeldReleaseTransitionsMatchTheActiveSneakSource() {
        Vec2 raw = new Vec2(-1.0F, 1.0F).normalized();
        Vec2 disabled = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, false, true, true, false, false, 1.0F);
        Vec2 input = simulate(raw, FORWARD, AutoSneak.Mode.INPUT, true, true, true, false, false, 1.0F);
        Vec2 packet = simulate(raw, FORWARD, AutoSneak.Mode.PACKET, true, true, true, false, false, 1.0F);
        Vec2 manualForcedInput = simulate(raw, FORWARD_SHIFT, AutoSneak.Mode.INPUT, true, true, true, false, false, 1.0F);

        assertVectorEquals(disabled, packet);
        assertVectorEquals(manualForcedInput, input);
        assertVectorEquals(manualForcedInput, simulate(raw, FORWARD_SHIFT, AutoSneak.Mode.PACKET, true, true, true, false, false, 1.0F));
        assertVectorEquals(disabled, simulate(raw, FORWARD, AutoSneak.Mode.PACKET, true, true, true, false, false, 1.0F));

        assertTrue(AutoSneakState.addsSneak(FORWARD, AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD)));
        assertFalse(AutoSneakState.addsSneak(FORWARD_SHIFT, AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, FORWARD_SHIFT)));
        assertFalse(AutoSneakState.addsSneak(FORWARD, AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, false, true, FORWARD)));
        assertTrue(AutoSneakState.shouldApplySneakSlowdown(true, false, true, false, true),
                "without the automatic PACKET marker vanilla slowdown must remain active");
    }

    @Test
    void enablingWithoutMovementAndAlternativeMovementStatesKeepVanillaState() {
        Input packetIdle = AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, true, IDLE);
        assertTrue(packetIdle.shift());
        Vec2 zero = simulate(new Vec2(0.0F, 0.0F), IDLE, AutoSneak.Mode.PACKET, true, true, true, false, false, 1.0F);
        assertVectorEquals(new Vec2(0.0F, 0.0F), zero);

        for (boolean allowed : new boolean[]{false}) {
            Input packetGated = AutoSneak.applyEffectiveInput(AutoSneak.Mode.PACKET, true, allowed, FORWARD);
            assertFalse(packetGated.shift());
            assertFalse(AutoSneakState.addsSneak(FORWARD, packetGated));
            Vec2 gated = simulate(new Vec2(0.0F, 1.0F), FORWARD, AutoSneak.Mode.PACKET, true, allowed,
                    true, false, false, 1.0F);
            Vec2 disabled = simulate(new Vec2(0.0F, 1.0F), FORWARD, AutoSneak.Mode.PACKET, false, true,
                    true, false, false, 1.0F);
            assertVectorEquals(disabled, gated);
        }
    }
}
