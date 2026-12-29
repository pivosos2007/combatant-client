/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.GuiOwner;
import combatant.client.features.gui.domain.ModuleSnapshot;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.Setting;

import java.util.List;
import java.util.Optional;

/** Read port for the unified module/settings catalog. */
public interface SettingQueryPort {

    long revision();

    List<ModuleSnapshot> modules();

    Optional<ModuleSnapshot> module(String moduleId);

    List<Setting> settings(GuiOwner owner);

    Optional<Setting> setting(SettingKey key);
}
