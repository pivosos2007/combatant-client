/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.player.simulation;

final class LocalPlayerSimulation extends PlayerMovementSimulation {

    LocalPlayerSimulation(PlayerActorState source, PlayerSimulationWorld world, SimulatedInput input,
                          double jumpMotion) {
        super(source, world, input, jumpMotion);
    }
}
