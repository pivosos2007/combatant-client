/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.mixins;

import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeState;
import combatant.client.runtime.ClientRuntimeTestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

final class MixinGuardsTest {

    @BeforeEach
    void setUp() {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
    }

    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void connectionMixinShouldInterceptClientPacketsAcrossRuntimeStates() {
        // BOOTING
        assertEquals(ClientRuntimeState.BOOTING, ClientRuntime.state());
        assertFalse(ConnectionMixin.shouldInterceptClientPackets(true, false));

        // ACTIVE
        ClientRuntime.markActive("test active");
        assertTrue(ConnectionMixin.shouldInterceptClientPackets(true, false));
        assertFalse(ConnectionMixin.shouldInterceptClientPackets(false, false));
        assertFalse(ConnectionMixin.shouldInterceptClientPackets(true, true));

        // SOFT_PANIC
        assertTrue(ClientRuntime.enterSoftPanic("test panic"));
        assertFalse(ConnectionMixin.shouldInterceptClientPackets(true, false));

        // Back to ACTIVE -> SHUTDOWN_PENDING
        assertTrue(ClientRuntime.exitSoftPanic("resume"));
        assertTrue(ConnectionMixin.shouldInterceptClientPackets(true, false));
        ClientRuntime.beginShutdown("test shutdown");
        assertFalse(ConnectionMixin.shouldInterceptClientPackets(true, false));
    }

    @Test
    void clientPacketListenerActiveClientThreadGuardRequiresAllThreeConditions() {
        assertTrue(ClientPacketListenerMixin.isActiveClientThread(true, true, true));
        assertFalse(ClientPacketListenerMixin.isActiveClientThread(false, true, true));
        assertFalse(ClientPacketListenerMixin.isActiveClientThread(true, false, true));
        assertFalse(ClientPacketListenerMixin.isActiveClientThread(true, true, false));
    }

    @Test
    void minecraftMixinImmediatePacingTargetBoundsAndDefaults() {
        assertEquals(240, combatant.client.runtime.PacingMath.immediatePacingTarget(0));
        assertEquals(240, combatant.client.runtime.PacingMath.immediatePacingTarget(-60));
        assertEquals(120, combatant.client.runtime.PacingMath.immediatePacingTarget(60));
        assertEquals(288, combatant.client.runtime.PacingMath.immediatePacingTarget(144));
        assertEquals(360, combatant.client.runtime.PacingMath.immediatePacingTarget(240));
    }
}
