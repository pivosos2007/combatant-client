/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter;

import combatant.client.features.gui.application.GuiApplication;

/** Default infrastructure composition for the presentation GUI host. */
public final class GuiApplicationFactory {
    private GuiApplicationFactory() { }

    public static GuiApplication create() {
        ConfigGuiModelAdapter settings = new ConfigGuiModelAdapter();
        HudConfigAdapter hud = new HudConfigAdapter();
        ConfigProfileAdapter profiles = new ConfigProfileAdapter();
        ThemeConfigAdapter themes = new ThemeConfigAdapter();
        return new GuiApplication(settings, settings, settings, hud, hud,
                profiles, profiles, themes, themes);
    }
}
