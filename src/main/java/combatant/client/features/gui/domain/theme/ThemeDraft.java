/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.theme;

import java.util.Objects;

/** Pure editable theme draft; persistence and application happen only through the editor use case. */
public record ThemeDraft(String id, String sourceId, String name, ThemePalette palette,
                         ThemeGradient windowGradient, ThemeGradient headerGradient,
                         ThemeGradient surfaceGradient, ThemeGradient cardGradient,
                         ThemeGradient strokeGradient) {
    public ThemeDraft {
        id = id == null || id.isBlank() ? null : id.trim();
        sourceId = sourceId == null || sourceId.isBlank() ? null : sourceId.trim();
        if (name == null || name.isBlank()) throw new IllegalArgumentException("Theme draft name must not be blank");
        Objects.requireNonNull(palette, "palette");
        Objects.requireNonNull(windowGradient, "windowGradient");
        Objects.requireNonNull(headerGradient, "headerGradient");
        Objects.requireNonNull(surfaceGradient, "surfaceGradient");
        Objects.requireNonNull(cardGradient, "cardGradient");
        Objects.requireNonNull(strokeGradient, "strokeGradient");
    }

    public static ThemeDraft from(ThemeDescriptor source, String name) {
        Objects.requireNonNull(source, "source");
        return new ThemeDraft(null, source.id(), name == null || name.isBlank() ? source.name() : name,
                source.palette(), source.windowGradient(), source.headerGradient(),
                source.surfaceGradient(), source.cardGradient(), source.strokeGradient());
    }

    public static ThemeDraft editing(ThemeDescriptor source) {
        Objects.requireNonNull(source, "source");
        return new ThemeDraft(source.id(), source.id(), source.name(),
                source.palette(), source.windowGradient(), source.headerGradient(),
                source.surfaceGradient(), source.cardGradient(), source.strokeGradient());
    }

    public boolean isNew() { return id == null; }

    public ThemeDraft withName(String nextName) {
        return new ThemeDraft(id, sourceId, nextName, palette, windowGradient, headerGradient,
                surfaceGradient, cardGradient, strokeGradient);
    }

    public ThemeDraft withPalette(ThemePalette nextPalette) {
        return new ThemeDraft(id, sourceId, name, nextPalette, windowGradient, headerGradient,
                surfaceGradient, cardGradient, strokeGradient);
    }

    public ThemeDraft withWindowGradient(ThemeGradient value) {
        return new ThemeDraft(id, sourceId, name, palette, value, headerGradient,
                surfaceGradient, cardGradient, strokeGradient);
    }

    public ThemeDraft withHeaderGradient(ThemeGradient value) {
        return new ThemeDraft(id, sourceId, name, palette, windowGradient, value,
                surfaceGradient, cardGradient, strokeGradient);
    }

    public ThemeDraft withSurfaceGradient(ThemeGradient value) {
        return new ThemeDraft(id, sourceId, name, palette, windowGradient, headerGradient,
                value, cardGradient, strokeGradient);
    }

    public ThemeDraft withCardGradient(ThemeGradient value) {
        return new ThemeDraft(id, sourceId, name, palette, windowGradient, headerGradient,
                surfaceGradient, value, strokeGradient);
    }

    public ThemeDraft withStrokeGradient(ThemeGradient value) {
        return new ThemeDraft(id, sourceId, name, palette, windowGradient, headerGradient,
                surfaceGradient, cardGradient, value);
    }
}
