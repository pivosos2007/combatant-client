/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.GuiProblem;

/** Current selected/configured state of one option in a group/flag setting. */
public record SettingOptionState(String id, boolean selected, boolean configured, boolean visible,
                                 boolean editable, GuiProblem refusal) {

    public SettingOptionState {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Option state id must not be blank");
        if (editable && refusal != null) throw new IllegalArgumentException("Editable option state carries refusal");
        if (!editable && refusal == null) throw new IllegalArgumentException("Disabled option state needs refusal");
    }
}
