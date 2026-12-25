/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */
package combatant.client.render.engine.renderer.ui.runtime.style;

import java.util.Locale;

/**
 * Analytic contour applied to an isolated retained layer ({@code layer: true}).
 *
 * <p>Clipping is lowered through the renderer's existing analytic clip records and never
 * requires a stencil attachment. {@link #BOUNDS} clips to the layer's transformed rectangular
 * bounds; {@link #ROUNDED} clips to the transformed rounded-rectangle contour using the node's
 * {@code borderRadius}/{@code radius}. Both modes are inherited by the complete layer content.</p>
 */
public enum UiLayerClip {
    /** No layer contour clip. */
    NONE,
    /** Rectangular transformed layer bounds. */
    BOUNDS,
    /** Rounded transformed layer bounds using the node corner radius. */
    ROUNDED;

    /**
     * Parses a normalized contract value.
     *
     * @param raw authored value, case-insensitive
     * @return the matching mode, or {@code null} for an unknown value
     */
    public static UiLayerClip parse(String raw) {
        if (raw == null) return null;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "", "none" -> NONE;
            case "bounds" -> BOUNDS;
            case "rounded" -> ROUNDED;
            default -> null;
        };
    }
}
