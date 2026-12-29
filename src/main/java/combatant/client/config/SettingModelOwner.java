/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

/** Setting-owner adapter that exposes the model object it presents. */
public interface SettingModelOwner extends SettingOwner {

    Object settingModel();

    static Object modelOf(SettingOwner owner) {
        return owner instanceof SettingModelOwner adapter ? adapter.settingModel() : owner;
    }
}
