/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.anticheat;

import combatant.client.util.network.TransferOrigin;
import net.minecraft.network.protocol.Packet;

/**
 * Timestamped, phased record of a real Minecraft packet flowing through a {@link HeadlessSession}.
 */
public record RecordedPacket(
        Packet<?> packet,
        TransferOrigin origin,
        long tick,
        long timeMs,
        PacketPhase phase,
        int sequence
) {
}
