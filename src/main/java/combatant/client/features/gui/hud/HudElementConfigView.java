/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.hud;

import combatant.client.config.ConfigNameProvider;
import combatant.client.config.ConfigProfileAppliedOwner;
import combatant.client.config.JsonConfigObject;
import combatant.client.config.SettingDef;
import combatant.client.config.SettingDefProvider;
import combatant.client.config.values.ConfigValue;

import java.util.List;
import java.util.Objects;

/** Config-layer adapter exposing one HUD element to config serialization and profiles. */
final class HudElementConfigView implements JsonConfigObject, ConfigNameProvider,
        SettingDefProvider, ConfigProfileAppliedOwner {

    private final BaseHudElement element;

    private HudElementConfigView(BaseHudElement element) {
        this.element = Objects.requireNonNull(element, "element");
    }

    static HudElementConfigView of(BaseHudElement element) {
        return element == null ? null : new HudElementConfigView(element);
    }

    @Override
    public List<ConfigValue<?>> getConfigValues() {
        return element.getConfigValues();
    }

    @Override
    public List<SettingDef> getSettingDefs() {
        return element.getSettingDefs();
    }

    @Override
    public String getConfigName() {
        return element.getConfigName();
    }

    @Override
    public void afterProfileApplied(boolean allowSave) {
        element.afterProfileApplied(allowSave);
    }
}
