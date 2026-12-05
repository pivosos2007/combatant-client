/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

/** Internal bridge for the view owned by a ClientLevel instance. */
public interface WorldViewOwner {
    ClientWorldView combatant$worldView();
    Iterable<net.minecraft.world.entity.Entity> combatant$observedEntities();
}
