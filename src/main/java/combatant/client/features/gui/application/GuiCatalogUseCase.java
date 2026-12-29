/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application;

import combatant.client.features.gui.application.port.SettingQueryPort;
import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.ModuleSnapshot;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.Setting;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Query facade used by GUI presentations; ports own all model access. */
public final class GuiCatalogUseCase {

    private final SettingQueryPort port;

    public GuiCatalogUseCase(SettingQueryPort port) {
        this.port = Objects.requireNonNull(port, "port");
    }

    public long revision() { return port.revision(); }

    public List<ModuleSnapshot> modules() { return List.copyOf(port.modules()); }

    public Optional<ModuleSnapshot> module(String moduleId) {
        if (moduleId == null || moduleId.isBlank()) return Optional.empty();
        return port.module(moduleId.trim());
    }

    public List<Setting> settings(GuiOwner owner) {
        Objects.requireNonNull(owner, "owner");
        return List.copyOf(port.settings(owner));
    }

    public List<Setting> moduleSettings(String moduleId) {
        return settings(GuiOwner.module(moduleId));
    }

    public Optional<Setting> setting(SettingKey key) {
        Objects.requireNonNull(key, "key");
        return port.setting(key);
    }
}
