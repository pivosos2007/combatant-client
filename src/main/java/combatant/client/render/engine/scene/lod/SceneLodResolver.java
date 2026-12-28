/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.scene.lod;

import combatant.client.render.engine.scene.spatial.SceneBoundingSphere;
import combatant.client.render.engine.scene.spatial.SceneSpatialRecord;
import combatant.client.render.engine.scene.visibility.SceneViewContext;

/**
 * Resolves LOD from projected screen size without relying on the game-option FOV or TAA jitter.
 */
public final class SceneLodResolver {
    private SceneLodResolver() {
    }

    /**
     * Caller-owned result storage for repeated resolves on the render thread. Every call
     * overwrites all fields; instances are mutable and must not be shared across threads.
     */
    public static final class Scratch {
        private int level = -1;
        private float projectedDiameterPixels;
        private float effectiveDiameterPixels;
        private boolean changed;

        public int level() { return level; }
        public float projectedDiameterPixels() { return projectedDiameterPixels; }
        public float effectiveDiameterPixels() { return effectiveDiameterPixels; }
        public boolean changed() { return changed; }
    }

    /**
     * Selects a detail level from projected diameter and the caller's previous selection.
     * With valid history, a transition requires strictly crossing the corresponding
     * hysteresis edge; without history, equality at a boundary selects the finer level.
     * Selection does not mutate the supplied history or perform visibility culling.
     * Non-finite projected size is replaced by positive infinity, independent of bias.
     *
     * @param profile ordered projected-diameter thresholds
     * @param view current projection and viewport context
     * @param sphere world-space bounds used for the size estimate
     * @param previousLevel previous stable level; out-of-range values disable hysteresis
     * @param lodBiasStops positive values bias toward coarser LODs; one stop halves effective size;
     *                     finite values are clamped to [-16, 16], non-finite values become zero
     * @return selected level, projected/effective pixel diameters and change relative to previousLevel
     * @throws IllegalArgumentException if profile, view or sphere is null
     */
    public static SceneLodSelection resolve(SceneLodProfile profile,
                                            SceneViewContext view,
                                            SceneBoundingSphere sphere,
                                            int previousLevel,
                                            float lodBiasStops) {
        Scratch result = new Scratch();
        resolve(profile, view, sphere, previousLevel, lodBiasStops, result);
        return new SceneLodSelection(result.level, result.projectedDiameterPixels,
                result.effectiveDiameterPixels, result.changed);
    }

    /**
     * Allocation-free variant writing the same selection into caller-owned scratch storage.
     *
     * @throws IllegalArgumentException if profile, view, sphere or result is null
     */
    public static void resolve(SceneLodProfile profile,
                               SceneViewContext view,
                               SceneBoundingSphere sphere,
                               int previousLevel,
                               float lodBiasStops,
                               Scratch result) {
        if (profile == null) throw new IllegalArgumentException("LOD profile is required");
        if (view == null) throw new IllegalArgumentException("scene view is required");
        if (sphere == null) throw new IllegalArgumentException("bounding sphere is required");
        if (result == null) throw new IllegalArgumentException("result scratch is required");

        float projected = view.projectedSphereDiameterPixels(
                sphere.x(), sphere.y(), sphere.z(), sphere.radius());
        if (!Float.isFinite(projected)) {
            // Missing/degenerate projection is fail-open toward maximum detail, never toward hiding.
            projected = Float.POSITIVE_INFINITY;
        }

        float clampedBias = Float.isFinite(lodBiasStops)
                ? Math.max(-16.0f, Math.min(16.0f, lodBiasStops)) : 0.0f;
        float effective = projected == Float.POSITIVE_INFINITY
                ? projected
                : clampedBias == 0.0f
                ? projected
                : (float) (projected * Math.pow(2.0, -clampedBias));

        int maxLevel = profile.levelCount() - 1;
        int level;
        if (previousLevel < 0 || previousLevel > maxLevel) {
            level = selectWithoutHistory(profile, effective);
        } else {
            level = previousLevel;
            float hysteresis = profile.hysteresisFraction();

            // Downshift only after crossing below the lower hysteresis edge.
            while (level < maxLevel) {
                float boundary = profile.boundaryToCoarser(level);
                if (!(effective < boundary * (1.0f - hysteresis))) break;
                level++;
            }

            // Upshift only after crossing above the upper hysteresis edge.
            while (level > 0) {
                float boundary = profile.boundaryToCoarser(level - 1);
                if (!(effective > boundary * (1.0f + hysteresis))) break;
                level--;
            }
        }

        result.level = level;
        result.projectedDiameterPixels = projected;
        result.effectiveDiameterPixels = effective;
        result.changed = level != previousLevel;
    }

    /**
     * Selects a detail level using the spatial record's current bounding sphere.
     *
     * @param profile ordered projected-diameter thresholds
     * @param view current projection and viewport context
     * @param record spatial record supplying the world-space sphere
     * @param previousLevel previous stable level; out-of-range values disable hysteresis
     * @param lodBiasStops detail bias in stops, as in {@link #resolve(SceneLodProfile, SceneViewContext, SceneBoundingSphere, int, float)}
     * @return the selection; no state is written back to the record
     * @throws IllegalArgumentException if profile, view or record is null
     */
    public static SceneLodSelection resolve(SceneLodProfile profile,
                                            SceneViewContext view,
                                            SceneSpatialRecord record,
                                            int previousLevel,
                                            float lodBiasStops) {
        if (record == null) throw new IllegalArgumentException("spatial record is required");
        return resolve(profile, view, record.sphere(), previousLevel, lodBiasStops);
    }

    /** Allocation-free variant using the spatial record's current bounding sphere. */
    public static void resolve(SceneLodProfile profile,
                               SceneViewContext view,
                               SceneSpatialRecord record,
                               int previousLevel,
                               float lodBiasStops,
                               Scratch result) {
        if (record == null) throw new IllegalArgumentException("spatial record is required");
        resolve(profile, view, record.sphere(), previousLevel, lodBiasStops, result);
    }

    private static int selectWithoutHistory(SceneLodProfile profile, float diameterPixels) {
        int level = 0;
        int maxLevel = profile.levelCount() - 1;
        while (level < maxLevel && diameterPixels < profile.boundaryToCoarser(level)) level++;
        return level;
    }
}
