/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.theme;

/** Optional linear gradient for one theme surface slot. */
public record ThemeGradient(boolean enabled, int start, int end, float angleDegrees) {
    public ThemeGradient {
        if (!Float.isFinite(angleDegrees)) throw new IllegalArgumentException("Gradient angle must be finite");
    }
}
