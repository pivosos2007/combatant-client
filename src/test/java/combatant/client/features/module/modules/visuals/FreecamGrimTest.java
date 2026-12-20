/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.visuals;

import combatant.client.anticheat.AntiCheatSuite;
import combatant.client.anticheat.AuditReport;
import combatant.client.anticheat.profiles.GrimAcProfile;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

final class FreecamGrimTest {
    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void cameraInputClearsSprintAndMovement() {
        Input sanitized = Freecam.sanitizeCameraInput();
        assertFalse(sanitized.forward());
        assertFalse(sanitized.backward());
        assertFalse(sanitized.left());
        assertFalse(sanitized.right());
        assertFalse(sanitized.jump());
        assertFalse(sanitized.shift());
        assertFalse(sanitized.sprint());
    }

    @Test
    void cameraStepNormalizesDiagonalAndKeepsVerticalSpeedIndependent() {
        Vec3 start = new Vec3(10, 64, -20);
        Vec3 moved = Freecam.cameraStep(start, 90, 1, 1, -1, Math.sqrt(2), 0.5);
        assertEquals(9, moved.x, 1.0e-6);
        assertEquals(63.5, moved.y, 1.0e-6);
        assertEquals(-19, moved.z, 1.0e-6);
        assertSame(start, Freecam.cameraStep(start, 90, 0, 0, 0, 2, 2));
    }

    @Test
    void enablingWithoutActivePlayerAutoDisablesCleanly() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("FreecamGrimTest");
        Freecam freecam = new Freecam();
        try {
            freecam.setEnabled(true);
            assertFalse(freecam.isEnabled(), "Freecam must auto-disable when !isCameraActive()");
            assertFalse(freecam.isCameraActive());
            assertFalse(freecam.freezePlayer());
            assertFalse(freecam.allowInteract());
        } finally {
            freecam.toggleBind().detach();
            freecam.getActionBinds().forEach(bind -> bind.detach());
        }
    }

    @Test
    void frozenPlayerPacketStreamPassesGrimAcProfile() {
        Input sanitized = Freecam.sanitizeCameraInput();
        AuditReport report = AntiCheatSuite.of(new GrimAcProfile()).run(session -> {
            Vec3 cameraPos = session.state().eyePosition();
            for (int tick = 0; tick < 20; tick++) {
                cameraPos = Freecam.cameraStep(cameraPos, 45.0f, 1, 0, 1, 0.8, 0.8);
                // Real player remains stationary with sanitized Input.EMPTY (no sprint, no movement)
                assertFalse(sanitized.sprint());
                session.stepVanillaMovement(0.0f, 0.0f, sanitized.jump(), sanitized.shift(), sanitized.sprint(), 0.0f, 0.0f);
                session.advanceTick();
            }
        });
        assertTrue(report.passed(), () -> "Freecam GrimAC packet stream failed:\n" + report.summary());
    }
}
