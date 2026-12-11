/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config;

import combatant.client.runtime.error.FailureRegistry;
import java.util.List;
import java.util.Objects;

/**
 * Coherent, independent semantic status snapshot for a setting or member:
 * visibility, editability, applicability, and operational health.
 */
public record SettingStatus(
        boolean visible,
        boolean editable,
        List<SettingReason> editRefusals,
        boolean applicable,
        List<SettingReason> inapplicabilityReasons,
        FailureRegistry.State health,
        Long incidentId) {

    public SettingStatus {
        editRefusals = editRefusals == null ? List.of() : List.copyOf(editRefusals);
        inapplicabilityReasons = inapplicabilityReasons == null ? List.of() : List.copyOf(inapplicabilityReasons);
        health = Objects.requireNonNull(health, "health");
        if (!editable && editRefusals.isEmpty()) {
            throw new IllegalArgumentException("Non-editable status requires at least one SettingReason");
        }
        if (!applicable && inapplicabilityReasons.isEmpty()) {
            throw new IllegalArgumentException("Non-applicable status requires at least one SettingReason");
        }
    }

    public static SettingStatus healthy(boolean visible) {
        return new SettingStatus(visible, true, List.of(), true, List.of(), FailureRegistry.State.HEALTHY, null);
    }

    public SettingReason primaryEditRefusal() {
        return editRefusals.isEmpty() ? null : editRefusals.getFirst();
    }

    public SettingReason primaryInapplicabilityReason() {
        return inapplicabilityReasons.isEmpty() ? null : inapplicabilityReasons.getFirst();
    }

    public boolean isHealthy() {
        return health == FailureRegistry.State.HEALTHY;
    }

    public boolean isBlockedByFailure() {
        return health != FailureRegistry.State.HEALTHY;
    }
}
