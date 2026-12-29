/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.GuiProblem;

/** Resolved visibility, editability, applicability and health for one setting model. */
public record SettingAvailability(boolean visible, GuiProblem hiddenReason, boolean editable, GuiProblem editRefusal,
                                  boolean applicable, GuiProblem inapplicableReason, boolean healthy,
                                  GuiProblem healthReason) {

    public SettingAvailability {
        if (editable && editRefusal != null) throw new IllegalArgumentException("Editable setting carries refusal");
        if (!healthy && healthReason == null) throw new IllegalArgumentException("Unhealthy setting needs reason");
    }

    public static SettingAvailability operational() {
        return new SettingAvailability(true, null, true, null, true, null, true, null);
    }

    public GuiProblem blockingProblem() {
        if (!healthy) return healthReason;
        if (!applicable) return inapplicableReason;
        if (!editable) return editRefusal;
        return null;
    }
}
