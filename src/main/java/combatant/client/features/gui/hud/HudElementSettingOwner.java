/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.config.SettingModelOwner;
import combatant.client.config.SettingOwner;
import combatant.client.config.SettingTextMetadata;
import combatant.client.config.SettingTextMetadataProvider;
import combatant.client.config.SettingTranslationOwner;
import combatant.client.config.values.ConfigValue;
import combatant.client.features.gui.hud.presentation.HudElementText;

/** Config/presentation owner adapter for one HUD element. */
public final class HudElementSettingOwner implements SettingOwner, SettingModelOwner,
        SettingTranslationOwner, SettingTextMetadataProvider {

    private final BaseHudElement element;

    HudElementSettingOwner(BaseHudElement element) {
        this.element = element;
    }

    @Override
    public String name() {
        return element.getId();
    }

    @Override
    public void saveConfig() {
        element.saveConfig();
    }

    @Override
    public Object settingModel() {
        return element;
    }

    @Override
    public String getTranslationKeyPrefix() {
        return HudElementText.translationPrefix(element);
    }

    @Override
    public SettingTextMetadata textMetadata(ConfigValue<?> value) {
        return element.settings().textMetadata(value);
    }
}
