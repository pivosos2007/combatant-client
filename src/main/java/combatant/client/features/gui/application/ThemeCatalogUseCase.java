/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.ThemeQueryPort;
import combatant.client.features.gui.domain.theme.ThemeCatalog;
import combatant.client.features.gui.domain.theme.ThemeDescriptor;
import combatant.client.features.gui.domain.theme.ThemeDraft;

import java.util.Objects;

public final class ThemeCatalogUseCase {
    private final ThemeQueryPort port;
    public ThemeCatalogUseCase(ThemeQueryPort port) { this.port = Objects.requireNonNull(port, "port"); }
    public ThemeCatalog catalog() {
        ThemeCatalog catalog = port.catalog();
        return catalog == null ? new ThemeCatalog(java.util.List.of(), null) : catalog;
    }
    public ThemeDraft draftFrom(String sourceId, String name) {
        ThemeCatalog catalog = catalog();
        String id = sourceId == null || sourceId.isBlank() ? catalog.activeThemeId() : sourceId.trim();
        ThemeDescriptor source = catalog.find(id);
        if (source == null && !catalog.themes().isEmpty()) source = catalog.themes().getFirst();
        if (source == null) return null;
        return ThemeDraft.from(source, name);
    }
    public ThemeDraft draftForEdit(String id) {
        ThemeDescriptor source = catalog().find(id);
        return source == null || source.builtin() ? null : ThemeDraft.editing(source);
    }
}
