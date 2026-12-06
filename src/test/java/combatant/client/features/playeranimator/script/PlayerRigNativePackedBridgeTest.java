/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.features.playeranimator.script;

import combatant.client.render.engine.renderer.ui.runtime.script.JavetRuntimeBootstrap;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Runs against the bundled native Javet, not a JS-only or fake ByteBuffer implementation. */
class PlayerRigNativePackedBridgeTest {
    @Test
    void commandsCrossTheNativeFloat64BufferAndPreserveOverflow() throws Exception {
        AutoCloseable owner = () -> { };
        try (var session = JavetRuntimeBootstrap.createRuntime(owner)) {
            session.execute("rig:test-bootstrap", PlayerRigScriptRuntime.bootstrap());
            session.execute("rig:test-pose", "playerRig.onPose((ctx, rig) => { "
                + "for(let i=0;i<300;i++)rig.move('head',i,i+1,i+2); "
                + "})");
            var bytes = session.bindFloat64("__combatant_rig_output_buffer", PlayerRigPackedCommands.VALUE_COUNT, false);
            assertNotNull(bytes);
            assertTrue(bytes.isReadOnly());
            session.execute("rig:test-enable", "__combatant_rig_enable_binary()");
            Object raw = session.function("__combatant_player_rig_execute").invoke((Object) new Object[0]);
            assertInstanceOf(List.class, raw);
            List<?> overflow = (List<?>) raw;
            assertEquals(256, ((Number) overflow.get(0)).intValue());
            var first = PlayerRigPackedCommands.decode(bytes, 256);
            var tail = PlayerRigScriptCommand.decode(overflow.get(1));
            assertEquals(44, tail.size());
            assertEquals(300, first.size() + tail.size());
            assertArrayEquals(new float[]{0,1,2}, first.getFirst().arguments());
            assertArrayEquals(new float[]{255,256,257}, first.getLast().arguments());
            assertArrayEquals(new float[]{256,257,258}, tail.getFirst().arguments());
            assertArrayEquals(new float[]{299,300,301}, tail.getLast().arguments());
        }
    }
}
