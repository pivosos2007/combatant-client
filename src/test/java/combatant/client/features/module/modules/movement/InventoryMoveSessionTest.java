/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import combatant.client.events.impl.PacketEvent;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.SharedConstants;
import net.minecraft.network.HashedStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.MenuType;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InventoryMoveSessionTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @SuppressWarnings("unchecked")
    private static InventoryMove queued() throws ReflectiveOperationException {
        var module = new InventoryMove();
        var field = InventoryMove.class.getDeclaredField("heldPackets");
        field.setAccessible(true);
        var queue = (List<ServerboundContainerClickPacket>) field.get(module);
        queue.add(new ServerboundContainerClickPacket(4, 0, (short) 1, (byte) 0,
                ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
        return module;
    }

    @Test void serverCloseEndsTheMatchingSessionWithoutReplayingClicks() throws Exception {
        var module = queued();
        var close = new PacketEvent.Receive(new ClientboundContainerClosePacket(4));
        module.onPacketReceive(close);
        assertFalse(close.isCancelled());
        assertFalse(module.hasHeldClicks());
    }

    @Test void reopeningEvenTheSameMenuIdInvalidatesOldClicks() throws Exception {
        var module = queued();
        module.onPacketReceive(new PacketEvent.Receive(
                new ClientboundOpenScreenPacket(4, MenuType.GENERIC_9x3, Component.empty())));
        assertFalse(module.hasHeldClicks());
    }
}
