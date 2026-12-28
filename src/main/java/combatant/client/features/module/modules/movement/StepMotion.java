/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.module.modules.movement;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.world.phys.Vec3;

final class StepMotion {
    private StepMotion() { }

    /** A step may only continue while the original local trajectory is still in effect. */
    static boolean interrupted(Packet<?> packet, int playerId) {
        return packet instanceof ClientboundPlayerPositionPacket
                || packet instanceof ClientboundRespawnPacket
                || packet instanceof ClientboundSetEntityMotionPacket motion && motion.id() == playerId;
    }

    /**
     * Position for one spoofed step-arc packet. Horizontal travel follows the
     * fraction of the step already climbed so the server receives one continuous
     * jump arc ending at the stepped column instead of an in-place vertical jump
     * followed by a horizontal ground snap.
     */
    static Vec3 arcPoint(Vec3 before, Vec3 after, double rise, double stepHeight) {
        if (before == null || after == null) return before != null ? before : Vec3.ZERO;
        if (!Double.isFinite(rise)) return before;
        if (!Double.isFinite(stepHeight) || stepHeight <= 1.0E-6) {
            return new Vec3(after.x, before.y + rise, after.z);
        }
        double fraction = Math.max(0.0, Math.min(1.0, rise / stepHeight));
        return new Vec3(
                before.x + (after.x - before.x) * fraction,
                before.y + rise,
                before.z + (after.z - before.z) * fraction);
    }
}
