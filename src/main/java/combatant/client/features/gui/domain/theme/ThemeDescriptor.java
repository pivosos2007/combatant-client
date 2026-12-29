/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.theme;

import java.util.Objects;

/** Immutable theme snapshot with palette and five surface gradient slots. */
public record ThemeDescriptor(String id, String name, boolean builtin, ThemePalette palette,
                              ThemeGradient windowGradient, ThemeGradient headerGradient,
                              ThemeGradient surfaceGradient, ThemeGradient cardGradient,
                              ThemeGradient strokeGradient) {
    public ThemeDescriptor {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Theme id must not be blank");
        if (name == null || name.isBlank()) name = id;
        Objects.requireNonNull(palette, "palette");
        Objects.requireNonNull(windowGradient, "windowGradient");
        Objects.requireNonNull(headerGradient, "headerGradient");
        Objects.requireNonNull(surfaceGradient, "surfaceGradient");
        Objects.requireNonNull(cardGradient, "cardGradient");
        Objects.requireNonNull(strokeGradient, "strokeGradient");
    }
}
