/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.adapter.config;

import combatant.client.features.gui.domain.GuiOwner;

import java.util.List;

/** Resolves config-backed setting declarations for one owner family. */
public interface ConfigSettingSource {

    boolean supports(GuiOwner owner);

    List<ConfigBinding> bindings(GuiOwner owner);

    void persist(GuiOwner owner);

    default long revision() { return 0L; }
}
