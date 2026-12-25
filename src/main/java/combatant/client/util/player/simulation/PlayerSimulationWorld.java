/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.simulation;

import combatant.client.util.entity.simulation.ActorSimulationWorld;
import combatant.client.util.world.observation.ClientWorldView;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/** Player-specific observation validation over the shared contextual query adapter. */
final class PlayerSimulationWorld extends ActorSimulationWorld {
    PlayerSimulationWorld(Player player, ClientWorldView view) {
        super(player, view);
    }

    boolean scopeCurrent(PlayerActorState source) {
        return scopeCurrent(source.observation(), source.actorAge());
    }

    boolean current(PlayerActorState source) {
        return scopeCurrent(source) && source.matches((Player) actor, view) && contextCurrent();
    }

    boolean canFallAtLeast(AABB box, double x, double z, double distance) {
        // Player.canFallAtLeast checks only the slab below the feet, not the whole moved body.
        double epsilon = 1.0E-7;
        return noCollision(new AABB(box.minX + epsilon + x, box.minY - distance - epsilon,
                box.minZ + epsilon + z, box.maxX - epsilon + x, box.minY, box.maxZ - epsilon + z));
    }
}
