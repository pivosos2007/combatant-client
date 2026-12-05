/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.UUID;

/** Detached client observations. Positions and bounds are in world blocks; velocity is in blocks/tick. */
public record WorldEntitySnapshot(WorldObservationStamp stamp, Coverage coverage, int loadedChunks, long requestedChunks,
                                  boolean truncated, List<EntityState> entities) {
    public WorldEntitySnapshot {
        entities = List.copyOf(entities);
    }

    public enum Coverage { COMPLETE, PARTIAL, UNKNOWN }

    public record EntityIdentity(long worldEpoch, int networkId, UUID uuid, long generation) { }

    public record EntityState(EntityIdentity identity, String typeId, Vec3 position, Vec3 previousPosition,
                              Vec3 velocity, AABB bounds, String pose, boolean alive, boolean invisible,
                              ItemState item) { }

    /** Item identity is scoped to the containing entity; this is metadata, not a native item asset. */
    public record ItemState(String itemId, int count, int damage, int maxDamage, String displayName) { }
}
