/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.core;
/**
 * Logical UI rectangle used by layout, viewport and overlay consumers. Coordinates increase
 * rightward and downward in the caller's layout space; no framebuffer scaling, clipping,
 * paint transform or screen-space conversion is performed here. The record does not validate
 * finite coordinates or nonnegative extents; consumers requiring usable geometry must check them.
 *
 * @param x left coordinate in logical pixels
 * @param y top coordinate in logical pixels
 * @param width horizontal extent in logical pixels
 * @param height vertical extent in logical pixels
 */
public record UiBounds(float x, float y, float width, float height) {
    /** Zero-area rectangle at the logical origin; not an absent-geometry sentinel. */
    public static final UiBounds ZERO = new UiBounds(0.0f, 0.0f, 0.0f, 0.0f);

    /** @return x + width, without normalization or overflow checking */
    public float right() {
        return x + width;
    }

    /** @return y + height, without normalization or overflow checking */
    public float bottom() {
        return y + height;
    }
}

