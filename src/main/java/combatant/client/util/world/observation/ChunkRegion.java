/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.util.world.observation;

import net.minecraft.core.SectionPos;
import net.minecraft.world.phys.AABB;

/** Inclusive horizontal chunk coordinates. A storage window can contain unloaded holes. */
public record ChunkRegion(int minX, int minZ, int maxX, int maxZ) {
    public ChunkRegion {
        if (minX > maxX || minZ > maxZ) throw new IllegalArgumentException("Inverted chunk region");
    }

    public static ChunkRegion covering(AABB box) {
        return new ChunkRegion(SectionPos.posToSectionCoord(box.minX), SectionPos.posToSectionCoord(box.minZ),
                SectionPos.posToSectionCoord(box.maxX), SectionPos.posToSectionCoord(box.maxZ));
    }

    public long width() { return (long) maxX - minX + 1; }
    public long depth() { return (long) maxZ - minZ + 1; }
    public long count() { return Math.multiplyExact(width(), depth()); }

    public boolean contains(ChunkRegion other) {
        return other.minX >= minX && other.maxX <= maxX && other.minZ >= minZ && other.maxZ <= maxZ;
    }

    public ChunkRegion intersection(ChunkRegion other) {
        int x0 = Math.max(minX, other.minX), z0 = Math.max(minZ, other.minZ);
        int x1 = Math.min(maxX, other.maxX), z1 = Math.min(maxZ, other.maxZ);
        return x0 > x1 || z0 > z1 ? null : new ChunkRegion(x0, z0, x1, z1);
    }
}
