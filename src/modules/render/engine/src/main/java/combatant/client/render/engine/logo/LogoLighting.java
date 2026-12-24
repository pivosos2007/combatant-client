/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.logo;

/** Emission color is sRGB; spill radius is measured relative to the width of the CB mesh. */
public record LogoLighting(int emissiveRgb, float intensity, float core, float halo,
                           float spillRadius, float spill, float contact) {
    public static final LogoLighting STUDIO = new LogoLighting(0xFF1624, 3.5f, 1f, 1.7f, .36f, 1.8f, .18f);

    public LogoLighting {
        intensity = bounded(intensity, 0, 16);
        core = bounded(core, 0, 4);
        halo = bounded(halo, 0, 8);
        spillRadius = bounded(spillRadius, .001f, 2);
        spill = bounded(spill, 0, 8);
        contact = bounded(contact, 0, 1);
    }

    private static float bounded(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : min;
    }
}
