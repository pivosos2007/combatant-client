/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.events.impl.WorldChangeEvent;
import combatant.client.runtime.ClientRuntime;
import combatant.client.runtime.ClientRuntimeTestSupport;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

final class FlightWorldChangeResetTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @AfterEach
    void tearDown() {
        ClientRuntimeTestSupport.resetFully();
    }

    @Test
    void worldChangeClearsVulcanGrimAndAntiKickPacketState() throws Exception {
        ClientRuntimeTestSupport.resetToBootingWithNoOpServices();
        ClientRuntime.markActive("FlightWorldChangeResetTest");
        Flight module = new Flight();
        try {
            var changed = Flight.class.getDeclaredMethod("onWorldChange", WorldChangeEvent.class);
            var vulcanFlags = Flight.class.getDeclaredField("vulcanFlags");
            var vulcanWait = Flight.class.getDeclaredField("vulcanWait");
            var grimTicks = Flight.class.getDeclaredField("grimTicks");
            var lastPacketY = Flight.class.getDeclaredField("lastPacketY");
            var flip = Flight.class.getDeclaredField("flip");
            var lastYaw = Flight.class.getDeclaredField("lastYaw");
            changed.setAccessible(true);
            vulcanFlags.setAccessible(true);
            vulcanWait.setAccessible(true);
            grimTicks.setAccessible(true);
            lastPacketY.setAccessible(true);
            flip.setAccessible(true);
            lastYaw.setAccessible(true);

            vulcanFlags.setInt(module, 1);
            vulcanWait.setBoolean(module, true);
            grimTicks.setInt(module, 4);
            lastPacketY.setDouble(module, 64.0);
            flip.setBoolean(module, true);
            lastYaw.setFloat(module, 45.0f);

            changed.invoke(module, new WorldChangeEvent(WorldChangeEvent.Reason.LEVEL_CHANGE, null));

            assertEquals(0, vulcanFlags.getInt(module));
            assertFalse(vulcanWait.getBoolean(module));
            assertEquals(0, grimTicks.getInt(module));
            assertEquals(Double.MAX_VALUE, lastPacketY.getDouble(module));
            assertFalse(flip.getBoolean(module));
            assertEquals(0.0f, lastYaw.getFloat(module));
        } finally {
            module.toggleBind().detach();
        }
    }
}