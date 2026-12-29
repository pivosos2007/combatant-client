/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.HudEditPort;
import combatant.client.features.gui.application.port.HudQueryPort;
import combatant.client.features.gui.application.port.MainSettingsQueryPort;
import combatant.client.features.gui.application.port.ProfileCommandPort;
import combatant.client.features.gui.application.port.ProfileQueryPort;
import combatant.client.features.gui.application.port.SettingEditPort;
import combatant.client.features.gui.application.port.SettingQueryPort;
import combatant.client.features.gui.application.port.ThemeCommandPort;
import combatant.client.features.gui.application.port.ThemeQueryPort;

import java.util.Objects;

/** Explicit application-service composition exposed to presentation hosts. */
public final class GuiApplication {

    public final GuiCatalogUseCase catalog;
    public final ChangeSettingUseCase settings;
    public final ToggleModuleUseCase modules;
    public final SearchModulesUseCase moduleSearch;
    public final MainSettingsCatalogUseCase mainSettings;
    public final HudCatalogUseCase hudCatalog;
    public final ChangeHudUseCase hudEdit;
    public final ProfileCatalogUseCase profiles;
    public final ManageProfilesUseCase profileCommands;
    public final ThemeCatalogUseCase themes;
    public final ThemeEditorUseCase themeEditor;

    public GuiApplication(SettingQueryPort settingQuery, SettingEditPort settingEdit,
                          MainSettingsQueryPort mainQuery, HudQueryPort hudQuery, HudEditPort hudEditPort,
                          ProfileQueryPort profileQuery, ProfileCommandPort profileCommands,
                          ThemeQueryPort themeQuery, ThemeCommandPort themeCommands) {
        Objects.requireNonNull(settingQuery, "settingQuery");
        Objects.requireNonNull(settingEdit, "settingEdit");
        this.catalog = new GuiCatalogUseCase(settingQuery);
        this.settings = new ChangeSettingUseCase(settingEdit);
        this.modules = new ToggleModuleUseCase(settingQuery, settingEdit);
        this.moduleSearch = new SearchModulesUseCase();
        this.mainSettings = new MainSettingsCatalogUseCase(Objects.requireNonNull(mainQuery, "mainQuery"));
        this.hudCatalog = new HudCatalogUseCase(Objects.requireNonNull(hudQuery, "hudQuery"));
        this.hudEdit = new ChangeHudUseCase(hudQuery, Objects.requireNonNull(hudEditPort, "hudEditPort"));
        this.profiles = new ProfileCatalogUseCase(Objects.requireNonNull(profileQuery, "profileQuery"));
        this.profileCommands = new ManageProfilesUseCase(
                Objects.requireNonNull(profileCommands, "profileCommands"));
        this.themes = new ThemeCatalogUseCase(Objects.requireNonNull(themeQuery, "themeQuery"));
        this.themeEditor = new ThemeEditorUseCase(themeQuery,
                Objects.requireNonNull(themeCommands, "themeCommands"));
    }
}
