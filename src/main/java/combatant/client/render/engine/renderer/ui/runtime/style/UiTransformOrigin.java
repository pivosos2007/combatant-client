/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

/**
 * One axis of a node's authored transform origin.
 *
 * <p>A relative origin is a fraction of the node's logical extent (0 = left/top, 0.5 = center,
 * 1 = right/bottom); an absolute origin is a logical-unit offset from the node's left/top edge.
 * The origin is resolved against the layout bounds before the node transform is composed.</p>
 *
 * @param value finite fraction when {@code relative}, otherwise finite logical units
 * @param relative whether {@code value} is a fraction of the node extent
 */
public record UiTransformOrigin(float value, boolean relative) {
    /** Centered origin used by both axes by default. */
    public static final UiTransformOrigin CENTER = new UiTransformOrigin(0.5f, true);

    public UiTransformOrigin {
        if (!Float.isFinite(value)) throw new IllegalArgumentException("Nonfinite transform origin");
    }

    /**
     * Resolves this origin in logical units relative to the node's bounds start.
     *
     * @param extent node bounds width or height in logical units
     * @return logical offset from the bounds start
     */
    public float resolve(float extent) {
        return relative ? value * extent : value;
    }
}
