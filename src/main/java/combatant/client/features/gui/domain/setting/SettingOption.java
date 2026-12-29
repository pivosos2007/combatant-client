/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.setting;

import combatant.client.features.gui.domain.GuiProblem;

import java.util.Objects;

/** One declared option of a selection setting. */
public record SettingOption(String id, String labelKey, boolean visible, boolean editable, GuiProblem refusal) {

    public SettingOption {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Option id must not be blank");
        if (editable && refusal != null) {
            throw new IllegalArgumentException("Editable option cannot carry a refusal: " + id);
        }
        if (!editable && refusal == null) {
            throw new IllegalArgumentException("Disabled option requires a refusal: " + id);
        }
    }

    public static SettingOption of(String id, String labelKey) {
        return new SettingOption(id, labelKey, true, true, null);
    }

    public static SettingOption disabled(String id, String labelKey, GuiProblem refusal) {
        return new SettingOption(id, labelKey, true, false, Objects.requireNonNull(refusal, "refusal"));
    }
}
