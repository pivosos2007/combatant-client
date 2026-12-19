/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.spatial;

import combatant.client.render.engine.scene.SceneDrawClass;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.world.phys.AABB;

/**
 * Borrowed, mutable record for one registration in the render-thread-owned spatial registry.
 * Handle, payload and semantic draw class are fixed; the world-space bounds and derived
 * bounding sphere change on relocation. Cell membership is maintained by the owning registry.
 * A retained record reference does not keep its registration active after removal or clear.
 */
public final class SceneSpatialRecord {
    private final long handle;
    private final SceneSpatialPayload payload;
    private final SceneDrawClass drawClass;
    private AABB bounds;
    private SceneBoundingSphere sphere;
    /** Packed keys of the current cell memberships; empty for the large-object route. */
    final LongArrayList sectionKeys = new LongArrayList();
    /** Whether the registry uses its separate large-object collection for this record. */
    boolean largeObject;

    SceneSpatialRecord(long handle, SceneSpatialPayload payload, SceneDrawClass drawClass, AABB bounds) {
        this.handle = handle;
        this.payload = payload;
        this.drawClass = drawClass == null ? SceneDrawClass.CUSTOM : drawClass;
        setBounds(bounds);
    }

    /**
     * Validates replacement world bounds and derives their sphere before replacing either field.
     * Does not update the registry's memberships; the registry must reindex after success.
     *
     * @param bounds non-null finite and ordered world-space box with a finite derived sphere
     * @throws IllegalArgumentException if bounds or the derived sphere are invalid;
     *                                  both previous fields remain unchanged
     */
    void setBounds(AABB bounds) {
        if (bounds == null) throw new IllegalArgumentException("Spatial bounds are required");
        if (!finite(bounds.minX) || !finite(bounds.minY) || !finite(bounds.minZ)
                || !finite(bounds.maxX) || !finite(bounds.maxY) || !finite(bounds.maxZ)) {
            throw new IllegalArgumentException("Spatial bounds contain non-finite coordinates");
        }
        if (bounds.minX > bounds.maxX || bounds.minY > bounds.maxY || bounds.minZ > bounds.maxZ) {
            throw new IllegalArgumentException("Spatial bounds are inverted");
        }
        SceneBoundingSphere nextSphere = SceneBoundingSphere.from(bounds);
        this.bounds = bounds;
        this.sphere = nextSphere;
    }

    private static boolean finite(double value) {
        return Double.isFinite(value);
    }

    public long handle() { return handle; }
    public SceneSpatialPayload payload() { return payload; }
    public SceneDrawClass drawClass() { return drawClass; }
    public AABB bounds() { return bounds; }
    public SceneBoundingSphere sphere() { return sphere; }
    public boolean largeObject() { return largeObject; }
    /** Returns the stored cell-membership count, zero for the large-object route. */
    public int sectionCount() { return sectionKeys.size(); }
}
