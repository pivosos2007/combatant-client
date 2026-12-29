/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.theme;

import combatant.client.features.gui.domain.EditOutcome;
import combatant.client.features.gui.domain.GuiProblem;
import java.util.Objects;

/** Receipt for theme mutations; descriptor is present for saves and null for activate/delete. */
public record ThemeReceipt(EditOutcome outcome, GuiProblem problem, String incidentId,
                           ThemeDescriptor theme) {
    public ThemeReceipt {
        Objects.requireNonNull(outcome, "outcome");
    }
    public static ThemeReceipt applied(ThemeDescriptor theme) {
        return new ThemeReceipt(EditOutcome.APPLIED, null, null, theme);
    }
    public static ThemeReceipt unchanged(ThemeDescriptor theme) {
        return new ThemeReceipt(EditOutcome.UNCHANGED, null, null, theme);
    }
    public static ThemeReceipt failed(GuiProblem problem, String incidentId) {
        return new ThemeReceipt(EditOutcome.FAILED, Objects.requireNonNull(problem), incidentId, null);
    }
    public boolean isApplied() { return outcome == EditOutcome.APPLIED; }
}
