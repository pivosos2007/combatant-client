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
import combatant.client.config.values.ActionBind;
import combatant.client.config.values.BooleanValue;
import combatant.client.config.values.ConfigValue;
import combatant.client.config.values.EnumValue;
import combatant.client.events.impl.EventSync;
import combatant.client.events.impl.PacketEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import combatant.client.util.aiming.RotationManager;
import combatant.client.util.aiming.RotationTarget;
import combatant.client.util.aiming.data.Rotation;
import combatant.client.util.aiming.features.MovementCorrection;
import combatant.client.util.combat.CombatStrikeController;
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

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class KillAuraRotationTimingTest {

    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    void setUp() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("KillAuraRotationTimingTest");
        RotationManager.INSTANCE.clear();
    }

    @AfterEach
    void tearDown() {
        RotationManager.INSTANCE.clear();
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void rotationTimingEnumContainsSnap() {
        assertNotNull(KillAura.RotationTiming.valueOf("SNAP"));
        assertNotNull(KillAura.RotationTiming.valueOf("NORMAL"));
        assertNotNull(KillAura.RotationTiming.valueOf("ON_TICK"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void snapTimingCanBeConfigured() throws Exception {
        KillAura aura = new KillAura();
        try {
            Field timingField = KillAura.class.getDeclaredField("rotationTiming");
            timingField.setAccessible(true);
            EnumValue<KillAura.RotationTiming> timing = (EnumValue<KillAura.RotationTiming>) timingField.get(aura);

            assertEquals(KillAura.RotationTiming.NORMAL, timing.get());
            timing.set(KillAura.RotationTiming.SNAP);
            assertEquals(KillAura.RotationTiming.SNAP, timing.get());

            // When disabled or without player, willAttackInTicks returns false safely
            assertFalse(aura.willAttackInTicks(0));
            assertFalse(aura.willAttackInTicks(null, 0));
            assertFalse(aura.willAttackInTicks(null, 5));
        } finally {
            detachModule(aura);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void snapTimingAndGrimCatleanHandoffPassGrimAcCompliance() throws Exception {
        KillAura aura = new KillAura();
        Criticals criticals = new Criticals();
        try {
            EnumValue<KillAura.RotationTiming> timing = findConfigValue(aura, "killauraRotationTiming", EnumValue.class);
            EnumValue<Criticals.SelectionMode> auraCriticals = findConfigValue(aura, "killauraCriticals", EnumValue.class);
            EnumValue<Criticals.Mode> critMode = findConfigValue(criticals, "mode", EnumValue.class);
            BooleanValue smartWait = findConfigValue(criticals, "criticals_catlean_smart_wait", BooleanValue.class);

            timing.set(KillAura.RotationTiming.SNAP);
            auraCriticals.set(Criticals.SelectionMode.SMART);
            critMode.set(Criticals.Mode.GRIM_CATLEAN);
            aura.setEnabled(true);
            criticals.setEnabled(true);

            assertTrue(aura.usesSmartCriticalTiming());
            assertTrue(criticals.usesNaturalKillAuraCrit());
            assertTrue(criticals.usesApexAirPacketCrit());

            smartWait.set(false);
            assertFalse(criticals.usesNaturalKillAuraCrit());
            smartWait.set(true);

            // Verify SNAP rotation lock stays active across crit-wait ticks and emits GrimAC-safe PosRot + Attack
            AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
                RotationManager manager = RotationManager.INSTANCE;
                for (int tick = 0; tick < 8; tick++) {
                    boolean jump = (tick == 1);
                    var step = session.stepVanillaMovement(0.0f, 0.0f, jump, false, false, 0.0f, 0.0f);

                    if (tick >= 2 && tick <= 5) {
                        manager.setRotationTarget(
                                new RotationTarget(new Rotation(12.0f, 8.0f), null, List.of(),
                                        aura.rotationLifetimeTicks(), 2.0f, true, MovementCorrection.SILENT, null),
                                10, aura);
                        try {
                            updateRotationManager(new Rotation(0.0f, 0.0f, true));
                        } catch (Exception e) {
                            throw new RuntimeException(e);
                        }
                        assertTrue(manager.ownsActiveRotation(aura));
                    }

                    if (tick == 5) {
                        Vec3 pos = step.position();
                        session.state().putTarget(VirtualPlayerState.DEFAULT_TARGET_ID,
                                new AABB(pos.x - 0.3, pos.y, pos.z + 2.0, pos.x + 0.3, pos.y + 1.8, pos.z + 2.6));
                        EventSync sync = new EventSync(0.0f, 0.0f);
                        manager.onSync(sync);
                        float yaw = manager.resolvePacketYaw(sync.getYaw());
                        float pitch = manager.resolvePacketPitch();

                        ServerboundMovePlayerPacket.PosRot microFall = Criticals.buildGrimMicroFallPacket(
                                pos.x, pos.y, pos.z, yaw, pitch, session.state().yaw(), false);
                        session.sendPacket(microFall);
                        manager.onPacketSend(new PacketEvent.Send(microFall));
                        session.sendPacket(ServerboundClientTickEndPacket.INSTANCE);
                        session.sendAttack(VirtualPlayerState.DEFAULT_TARGET_ID, true);
                        manager.release(aura, true);
                    }
                    session.advanceTick();
                }
            });
            assertTrue(report.passed(), () -> "KillAura SNAP + GRIM_CATLEAN violated GrimAC:\n" + report.summary());
        } finally {
            aura.setEnabled(false);
            criticals.setEnabled(false);
            detachModule(aura);
            detachModule(criticals);
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void grimModeEnforcesReachMultiActionsPacketWindowAndLegitSprintReset() {
        KillAura aura = new KillAura();
        try {
            BooleanValue grimMode = findConfigValue(aura, "killauraGrimMode", BooleanValue.class);
            assertFalse(grimMode.get());
            assertFalse(aura.isGrimMode());

            grimMode.set(true);
            assertTrue(aura.isGrimMode());

            // Grim reach clamp strictly enforces <= 3.0 and rejects non-finite/negative reach
            assertEquals(3.0, KillAura.clampGrimReach(4.5), 1.0e-6);
            assertEquals(2.8, KillAura.clampGrimReach(2.8), 1.0e-6);
            assertEquals(0.0, KillAura.clampGrimReach(-1.0), 1.0e-6);
            assertEquals(0.0, KillAura.clampGrimReach(Double.NaN), 1.0e-6);

            // Grim packet window & MultiActions gate rejects usingItem, mining, open container, post-move, or blocked actions
            assertTrue(KillAura.canAttackInGrimWindow(false, false, false, false, true, true));
            assertFalse(KillAura.canAttackInGrimWindow(true, false, false, false, true, true));
            assertFalse(KillAura.canAttackInGrimWindow(false, true, false, false, true, true));
            assertFalse(KillAura.canAttackInGrimWindow(false, false, true, false, true, true));
            assertFalse(KillAura.canAttackInGrimWindow(false, false, false, true, true, true));
            assertFalse(KillAura.canAttackInGrimWindow(false, false, false, false, false, true));
            assertFalse(KillAura.canAttackInGrimWindow(false, false, false, false, true, false));

            // Grim sprint reset downgrades PACKET toggle to LEGIT while preserving LEGIT/DEFAULT/NONE
            assertEquals(CombatStrikeController.SprintResetMode.LEGIT,
                    KillAura.resolveGrimSprintResetMode(CombatStrikeController.SprintResetMode.PACKET));
            assertEquals(CombatStrikeController.SprintResetMode.LEGIT,
                    KillAura.resolveGrimSprintResetMode(CombatStrikeController.SprintResetMode.LEGIT));
            assertEquals(CombatStrikeController.SprintResetMode.NONE,
                    KillAura.resolveGrimSprintResetMode(CombatStrikeController.SprintResetMode.NONE));
        } finally {
            detachModule(aura);
        }
    }

    private static void updateRotationManager(Rotation playerRotation) throws Exception {
        Method update = RotationManager.class.getDeclaredMethod("update", Rotation.class);
        update.setAccessible(true);
        update.invoke(RotationManager.INSTANCE, playerRotation);
    }

    @SuppressWarnings("unchecked")
    private static <T extends ConfigValue<?>> T findConfigValue(combatant.client.features.module.Module module,
                                                                String name, Class<T> type) {
        for (ConfigValue<?> value : module.getConfigValues()) {
            if (name.equals(value.getName())) {
                return (T) value;
            }
        }
        throw new AssertionError("Missing config value: " + name);
    }

    private static void detachModule(combatant.client.features.module.Module module) {
        module.toggleBind().detach();
        for (ActionBind bind : module.getActionBinds()) {
            bind.detach();
        }
    }
}
