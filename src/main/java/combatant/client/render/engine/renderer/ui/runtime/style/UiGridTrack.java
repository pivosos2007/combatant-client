/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

/** A track's border-to-border limits and optional positive fractional weight. */
public record UiGridTrack(float min, float max, float fraction) {
    public static final UiGridTrack AUTO = new UiGridTrack(0.0f, Float.POSITIVE_INFINITY, 0.0f);

    public UiGridTrack {
        if (!Float.isFinite(min) || min < 0.0f || Float.isNaN(max) || max < min
                || !Float.isFinite(fraction) || fraction < 0.0f
                || (fraction > 0.0f && max != Float.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("Invalid grid track");
        }
        if (min == 0.0f) min = 0.0f;
        if (max == 0.0f) max = 0.0f;
        if (fraction == 0.0f) fraction = 0.0f;
    }

    public static UiGridTrack fixed(float size) { return new UiGridTrack(size, size, 0.0f); }
    public static UiGridTrack fr(float weight) { return minmaxFr(0.0f, weight); }
    public static UiGridTrack minmax(float min, float max) { return new UiGridTrack(min, max, 0.0f); }

    public static UiGridTrack minmaxFr(float min, float weight) {
        if (!(weight > 0.0f)) throw new IllegalArgumentException("Grid fraction must be positive");
        return new UiGridTrack(min, Float.POSITIVE_INFINITY, weight);
    }

    public boolean fixed() { return min == max; }
}
