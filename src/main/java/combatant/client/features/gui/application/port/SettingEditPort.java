/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.application.port;

import combatant.client.features.gui.domain.EditReceipt;
import combatant.client.features.gui.domain.SettingKey;
import combatant.client.features.gui.domain.setting.SettingEdit;

/** Authoritative write port for settings and module activation. */
public interface SettingEditPort {

    EditReceipt apply(SettingEdit edit);

    EditReceipt setModuleEnabled(String moduleId, boolean enabled);

    default EditReceipt setModuleListed(String moduleId, boolean shown) {
        return EditReceipt.prohibited(combatant.client.features.gui.domain.GuiProblem.of("gui.edit.unsupported", moduleId));
    }

    void persistSetting(SettingKey key);

    void persistModule(String moduleId);
}
