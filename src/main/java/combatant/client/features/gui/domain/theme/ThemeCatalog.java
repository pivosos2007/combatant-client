/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.theme;

import java.util.List;
import java.util.Objects;

/** Immutable list of available themes and the active theme identity. */
public record ThemeCatalog(List<ThemeDescriptor> themes, String activeThemeId) {
    public ThemeCatalog {
        themes = List.copyOf(Objects.requireNonNull(themes, "themes"));
    }
    public ThemeDescriptor find(String id) {
        if (id == null) return null;
        for (ThemeDescriptor theme : themes) if (theme.id().equals(id)) return theme;
        return null;
    }
}
