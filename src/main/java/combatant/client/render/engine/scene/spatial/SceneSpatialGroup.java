/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

import net.minecraft.world.phys.AABB;

/**
 * Borrowed coarse visibility group of occupied section cells. Its bounds conservatively
 * cover every occupied section in the group, so callers may reject the complete group with
 * cheap CPU frustum checks before visiting individual cells or records.
 */
public interface SceneSpatialGroup {
    /** Returns the union bounds of all occupied sections currently in this group. */
    AABB bounds();
    /** Returns the number of occupied section cells in this group. */
    int sectionCount();
    /**
     * Enumerates occupied cells in this group synchronously.
     *
     * @param visitor callback, or null to skip enumeration
     * @return true if enumeration completed or was skipped, false if the visitor stopped it
     */
    boolean visitSections(SceneSpatialSectionVisitor visitor);
}
