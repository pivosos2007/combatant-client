/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.gui.domain.profile;

import combatant.client.features.gui.domain.GuiProblem;
import java.util.Objects;

/** Query result for a profile diff with explicit failure instead of a fake empty diff. */
public record ProfileDiffResult(ProfileDiff diff, GuiProblem problem) {
    public ProfileDiffResult {
        Objects.requireNonNull(diff, "diff");
    }
    public static ProfileDiffResult ok(ProfileDiff diff) { return new ProfileDiffResult(diff, null); }
    public static ProfileDiffResult failed(ProfileCategory category, GuiProblem problem) {
        return new ProfileDiffResult(ProfileDiff.empty(category), Objects.requireNonNull(problem));
    }
    public boolean succeeded() { return problem == null; }
}
