/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.combat;

import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.VirtualPlayerState;
import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.config.model.LoadResult;
import combatant.client.config.model.MutationResult;
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.config.values.NumberValue;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationUtil;
import combatant.client.util.combat.SprintController;
import net.minecraft.SharedConstants;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class CriticalsGrimCatleanTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("CriticalsGrimCatleanTest");
        RotationManager.INSTANCE.clear();
        SprintController.INSTANCE.resetSession();
    }

    @AfterEach
    void tearDown() {
        RotationManager.INSTANCE.clear();
        SprintController.INSTANCE.resetSession();
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    @SuppressWarnings("unchecked")
    void modeEnumSupportsGrimCatleanAndAliasesWithoutCollisions() {
        Criticals module = new Criticals();
        try {
            EnumValue<Criticals.Mode> mode = findConfigValue(module, "mode", EnumValue.class);

            // All existing modes remain intact
            for (String expectedId : List.of("off", "jump", "packet", "no_ground", "timer", "vulcan_297", "grim_catlean")) {
                assertTrue(mode.getOptions().contains(expectedId), "Missing mode option: " + expectedId);
            }

            // Canonical ID and aliases resolve cleanly to GRIM_CATLEAN
            assertEquals(MutationResult.Outcome.APPLIED, mode.setById("grim_catlean").outcome());
            assertEquals(Criticals.Mode.GRIM_CATLEAN, mode.get());
            assertEquals("grim_catlean", mode.toJson());

            assertEquals(MutationResult.Outcome.APPLIED, mode.set(Criticals.Mode.JUMP).outcome());
            assertEquals(LoadResult.Status.APPLIED, mode.fromJson("catlean").status());
            assertEquals(Criticals.Mode.GRIM_CATLEAN, mode.get());

            assertEquals(MutationResult.Outcome.APPLIED, mode.set(Criticals.Mode.OFF).outcome());
            assertEquals(LoadResult.Status.APPLIED, mode.fromJson("thunderhack").status());
            assertEquals(Criticals.Mode.GRIM_CATLEAN, mode.get());
        } finally {
            detachModule(module);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void catleanSettingsRespectVisibilityAndBoundsContracts() {
        Criticals module = new Criticals();
        try {
            EnumValue<Criticals.Mode> mode = findConfigValue(module, "mode", EnumValue.class);
            BooleanValue airPacket = findConfigValue(module, "criticals_catlean_air_packet", BooleanValue.class);
            BooleanValue smartWait = findConfigValue(module, "criticals_catlean_smart_wait", BooleanValue.class);
            NumberValue<Integer> maxWaitTicks = findConfigValue(module, "criticals_catlean_max_wait_ticks", NumberValue.class);
            BooleanValue autoJump = findConfigValue(module, "criticals_catlean_auto_jump", BooleanValue.class);

            assertTrue(airPacket.get());
            assertTrue(smartWait.get());
            assertEquals(6, maxWaitTicks.get());
            assertFalse(autoJump.get());

            // Hidden when not in GRIM_CATLEAN
            mode.set(Criticals.Mode.JUMP);
            assertFalse(airPacket.isVisible());
            assertFalse(smartWait.isVisible());
            assertFalse(maxWaitTicks.isVisible());
            assertFalse(autoJump.isVisible());

            // Visible when GRIM_CATLEAN is selected
            mode.set(Criticals.Mode.GRIM_CATLEAN);
            module.setEnabled(true);
            assertTrue(airPacket.isVisible());
            assertTrue(smartWait.isVisible());
            assertTrue(maxWaitTicks.isVisible());
            assertTrue(autoJump.isVisible());

            assertTrue(module.usesNaturalKillAuraCrit());
            assertTrue(module.usesApexAirPacketCrit());
            assertFalse(module.requestsAutoJump());

            smartWait.set(false);
            assertFalse(module.usesNaturalKillAuraCrit());

            autoJump.set(true);
            assertTrue(module.requestsAutoJump());

            airPacket.set(false);
            assertFalse(module.usesApexAirPacketCrit());

            // NumberValue enforces min=1, max=12
            assertEquals(MutationResult.Outcome.APPLIED, maxWaitTicks.set(1).outcome());
            assertEquals(1, maxWaitTicks.get());
            assertEquals(MutationResult.Outcome.APPLIED, maxWaitTicks.set(12).outcome());
            assertEquals(12, maxWaitTicks.get());
            assertEquals(MutationResult.Outcome.APPLIED, maxWaitTicks.set(0).outcome());
            assertEquals(1, maxWaitTicks.get());
            assertEquals(MutationResult.Outcome.APPLIED, maxWaitTicks.set(13).outcome());
            assertEquals(12, maxWaitTicks.get());
        } finally {
            module.setEnabled(false);
            detachModule(module);
        }
    }

    @Test
    void grimAirbornePacketEligibilityRejectsGroundAscendingFallingAndExemptions() {
        // Strictly eligible only at airborne apex/initial downward tick with zero fallDistance and clear env
        assertTrue(Criticals.isGrimAirbornePacketEligible(true, false, 0.0, 0.0));
        assertTrue(Criticals.isGrimAirbornePacketEligible(true, false, -0.0784, 0.0));

        // Grounded -> strictly disallowed
        assertFalse(Criticals.isGrimAirbornePacketEligible(true, true, 0.0, 0.0));
        // Ascending -> disallowed
        assertFalse(Criticals.isGrimAirbornePacketEligible(true, false, 0.08, 0.0));
        assertFalse(Criticals.isGrimAirbornePacketEligible(true, false, 0.42, 0.0));
        // Already falling naturally -> unnecessary
        assertFalse(Criticals.isGrimAirbornePacketEligible(true, false, -0.15, 0.15));
        // Environmental exemption (fluid, cobweb, climbable, elytra, levitation, slow falling, blindness)
        assertFalse(Criticals.isGrimAirbornePacketEligible(false, false, -0.02, 0.0));
    }

    @Test
    void grimMicroFallPacketUsesExactOffsetUnwrappedYawAndPassesGrimAc() {
        double x = 1.25;
        double y = 65.25;
        double z = -3.5;
        float serverYaw = 355.0f;
        float targetYaw = 5.0f;
        float pitch = 95.0f;

        ServerboundMovePlayerPacket.PosRot packet =
                Criticals.buildGrimMicroFallPacket(x, y, z, targetYaw, pitch, serverYaw, false);

        assertEquals(x, packet.getX(0.0), 1.0E-9);
        assertEquals(y - 1.0E-6, packet.getY(0.0), 1.0E-12);
        assertEquals(z, packet.getZ(0.0), 1.0E-9);
        assertEquals(RotationUtil.withFixedYaw(targetYaw, serverYaw), packet.getYRot(0.0f), 1.0E-4f);
        assertEquals(90.0f, packet.getXRot(0.0f), 1.0E-4f);
        assertFalse(packet.isOnGround());

        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            session.sendSprint(true);
            for (int tick = 0; tick < 12; tick++) {
                boolean jump = (tick == 1);
                var step = session.stepVanillaMovement(0.0f, 0.0f, jump, false, true, 0.0f, 0.0f);

                // Jump apex tick in vanilla physics: airborne with small/non-positive vertical velocity before landing
                if (tick == 6) {
                    Vec3 pos = step.position();
                    session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID,
                            new AABB(pos.x - 0.3, pos.y, pos.z + 2.0, pos.x + 0.3, pos.y + 1.8, pos.z + 2.6));

                    // Stop sprint + emit Grim micro-fall PosRot + attack + swing cleanly
                    session.sendSprint(false);
                    ServerboundMovePlayerPacket.PosRot microFall = Criticals.buildGrimMicroFallPacket(
                            pos.x, pos.y, pos.z, 0.0f, 0.0f, session.state().yaw(), false);
                    session.sendPacket(microFall);
                    session.sendPacket(ServerboundClientTickEndPacket.INSTANCE);
                    session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
                }
                session.advanceTick();
            }
        });

        assertTrue(report.passed(), () -> "GRIM_CATLEAN micro-fall packet violated GrimAC:\n" + report.summary());
    }

    @Test
    void catleanMaxWaitTicksCapsStarvationAndDeduplicatesSameTick() {
        Criticals module = new Criticals();
        try {
            // Holds ticks 10, 11, 12 (maxWaitTicks = 3) and releases on tick 13
            assertFalse(module.consumeCatleanWaitTick(10, 42, 3));
            // Same-tick repeated calls do not advance the counter twice
            assertFalse(module.consumeCatleanWaitTick(10, 42, 3));

            assertFalse(module.consumeCatleanWaitTick(11, 42, 3));
            assertFalse(module.consumeCatleanWaitTick(12, 42, 3));
            assertTrue(module.isCatleanWaitCapReached(13, 42, 3));
            assertTrue(module.consumeCatleanWaitTick(13, 42, 3));

            // Target change resets wait counter cleanly
            assertFalse(module.consumeCatleanWaitTick(14, 99, 3));
            assertFalse(module.isCatleanWaitCapReached(15, 99, 3));
        } finally {
            detachModule(module);
        }
    }

    @Test
    void grimMicroFallGuardsRejectPostMovementDeepFallAndSameTickDuplicates() {
        Criticals module = new Criticals();
        try {
            assertTrue(module.canSendGrimMicroFallNow(false, 20, 0.0));
            assertTrue(module.canSendGrimMicroFallNow(false, 20, -0.0784));
            assertFalse(module.canSendGrimMicroFallNow(true, 20, -0.02));
            assertFalse(module.canSendGrimMicroFallNow(false, 20, 0.05));
            assertFalse(module.canSendGrimMicroFallNow(false, 20, -0.25));
            assertFalse(module.canSendGrimMicroFallNow(false, 20, Double.NaN));
        } finally {
            detachModule(module);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends ConfigValue<?>> T findConfigValue(Criticals module, String name, Class<T> type) {
        for (ConfigValue<?> value : module.getConfigValues()) {
            if (name.equals(value.getName())) {
                return (T) value;
            }
        }
        throw new AssertionError("Missing config value: " + name);
    }

    private static void detachModule(Criticals module) {
        module.toggleBind().detach();
        for (ActionBind bind : module.getActionBinds()) {
            bind.detach();
        }
    }
}
