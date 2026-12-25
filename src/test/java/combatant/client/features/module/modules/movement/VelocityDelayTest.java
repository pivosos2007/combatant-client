/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VelocityDelayTest {
    @Test void loweringDelayCannotLetANewerImpulseOvertakeAnOlderOne() {
        var queue = new Velocity.DelayedMotion();
        var first = new ClientboundSetEntityMotionPacket(7, new Vec3(1, 0, 0));
        var second = new ClientboundSetEntityMotionPacket(7, Vec3.ZERO);
        queue.add(first, 3);
        queue.tick();
        queue.add(second, 0);
        queue.tick();
        assertNull(queue.poll(false));
        queue.tick();
        assertSame(first, queue.poll(false));
        assertSame(second, queue.poll(false));
        assertTrue(queue.isEmpty());
    }

    @Test void correctionDrainsOnceButWorldChangeDiscardsPendingMotion() {
        var queue = new Velocity.DelayedMotion();
        var packet = new ClientboundSetEntityMotionPacket(7, Vec3.ZERO);
        queue.add(packet, 20);
        assertSame(packet, queue.poll(true));
        assertNull(queue.poll(true));
        queue.add(packet, 20);
        queue.clear();
        assertNull(queue.poll(true));
    }
}
