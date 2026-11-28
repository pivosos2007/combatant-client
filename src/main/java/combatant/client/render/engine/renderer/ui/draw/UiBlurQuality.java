/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.draw;

/** Backend-neutral blur quality used by semantic effect/backdrop commands. */
public enum UiBlurQuality {
    LOW(0, 2),
    MEDIUM(1, 3),
    HIGH(2, 3),
    ULTRA(3, 5),
    LIQUID_GLASS(4, 4);

    public static final UiBlurQuality DEFAULT = MEDIUM;
    public static final UiBlurQuality GLASS = LIQUID_GLASS;
    public static final float DEFAULT_OFFSET_PX = 1.0f;
    public static final float GLASS_OFFSET_PX = 1.15f;

    public final int id;
    public final int iterations;

    UiBlurQuality(int id, int iterations) {
        this.id = id;
        this.iterations = iterations;
    }

}
