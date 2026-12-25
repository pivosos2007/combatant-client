/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

import net.minecraft.world.phys.AABB;

/**
 * Borrowed occupied section cell exposed during spatial registry enumeration.
 * Its coordinates are section indices; its bounds span the 16-block world-space cell,
 * not the union of resident record bounds. Membership is live, not a detached snapshot.
 * Use on the registry's owning render thread; do not mutate the registry while enumerating it.
 */
public interface SceneSpatialSection {
    /** Returns the packed Minecraft section-position key. */
    long key();
    int sectionX();
    int sectionY();
    int sectionZ();
    /** Returns the world-space section cell bounds, in block coordinates. */
    AABB bounds();
    /** Returns the current number of record memberships in this cell, not a global unique count. */
    int recordCount();
    /**
     * Enumerates current cell memberships synchronously. A record can also belong to other cells.
     *
     * @param visitor callback, or null to skip enumeration
     * @return true if enumeration completed or was skipped, false if the visitor stopped it
     */
    boolean visitRecords(SceneSpatialVisitor visitor);
}
