/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter;

import combatant.client.features.gui.application.port.ThemeCommandPort;
import combatant.client.features.gui.application.port.ThemeQueryPort;
import combatant.client.features.gui.domain.theme.ThemeCatalog;
import combatant.client.features.gui.domain.theme.ThemeDescriptor;
import combatant.client.features.gui.domain.theme.ThemeDraft;
import combatant.client.features.gui.domain.theme.ThemeGradient;
import combatant.client.features.gui.domain.theme.ThemePalette;
import combatant.client.features.theme.Theme;
import combatant.client.features.theme.Themes;

import java.util.ArrayList;
import java.util.List;

/** Adapter exposing existing theme storage/apply facade through pure theme ports. */
public final class ThemeConfigAdapter implements ThemeQueryPort, ThemeCommandPort {

    @Override
    public ThemeCatalog catalog() {
        List<ThemeDescriptor> out = new ArrayList<>();
        for (Themes.ThemeEntry entry : Theme.themes()) {
            if (entry != null) out.add(descriptor(entry));
        }
        return new ThemeCatalog(out, Theme.currentId());
    }

    private static ThemeDescriptor descriptor(Themes.ThemeEntry entry) {
        Themes.Theme theme = entry.theme();
        ThemePalette palette = new ThemePalette(
                theme.windowBg(), theme.windowHeader(), theme.windowStroke(), theme.surface(),
                theme.surfaceHover(), theme.cardEnabled(), theme.cardDisabled(), theme.textPrimary(),
                theme.textMuted(), theme.accent(), theme.accentSoft(), theme.strokeSoft());
        return new ThemeDescriptor(entry.getId(), entry.name(), entry.builtin(), palette,
                gradient(entry.windowGradient(), theme.windowBg()),
                gradient(entry.headerGradient(), theme.windowHeader()),
                gradient(entry.surfaceGradient(), theme.surface()),
                gradient(entry.cardGradient(), theme.cardEnabled()),
                gradient(entry.strokeGradient(), theme.windowStroke()));
    }

    private static ThemeGradient gradient(Themes.GradientSpec spec, int fallbackColor) {
        if (spec == null) return new ThemeGradient(false, fallbackColor, fallbackColor, 90f);
        return new ThemeGradient(spec.enabled(), spec.start(), spec.end(), spec.angleDeg());
    }

    private static Themes.GradientSpec spec(ThemeGradient gradient) {
        return new Themes.GradientSpec(gradient.enabled(), gradient.start(), gradient.end(), gradient.angleDegrees());
    }

    private static Themes.ThemeEntry entry(String id, ThemeDraft draft) {
        ThemePalette palette = draft.palette();
        Themes.Theme theme = new Themes.Theme(
                palette.windowBg(), palette.windowHeader(), palette.windowStroke(), palette.surface(),
                palette.surfaceHover(), palette.cardEnabled(), palette.cardDisabled(), palette.textPrimary(),
                palette.textMuted(), palette.accent(), palette.accentSoft(), palette.strokeSoft());
        return new Themes.ThemeEntry(id, draft.name(), false, theme,
                spec(draft.windowGradient()), spec(draft.headerGradient()), spec(draft.surfaceGradient()),
                spec(draft.cardGradient()), spec(draft.strokeGradient()));
    }

    @Override
    public ThemeDescriptor saveDraft(ThemeDraft draft, boolean select) throws Exception {
        String id = draft.id() == null ? Theme.uniqueCustomId(draft.name()) : draft.id();
        Themes.ThemeEntry saved = Theme.saveCustomTheme(entry(id, draft), select);
        return saved == null ? null : descriptor(saved);
    }

    @Override
    public boolean deleteCustom(String id) throws Exception {
        return Theme.deleteCustomTheme(id);
    }

    @Override
    public void activate(String id) throws Exception {
        Theme.setTheme(id);
    }
}
