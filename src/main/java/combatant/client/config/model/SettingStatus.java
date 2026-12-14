/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.config.model;

/**
 * Current presentation-independent state of one setting value.
 * Every false flag carries the typed reason that produced it.
 */
public record SettingStatus(boolean visible, Reason hiddenReason,
                            boolean editable, Reason editRefusal,
                            boolean applicable, Reason inapplicableReason,
                            Health health, Reason healthReason) {

    public enum Health { OPERATIONAL, FAILED, QUARANTINED, RECOVERING }

    public static SettingStatus of(boolean visible, Reason hiddenReason,
                                   boolean editable, Reason editRefusal,
                                   boolean applicable, Reason inapplicableReason,
                                   Health health, Reason healthReason) {
        return new SettingStatus(visible, hiddenReason, editable, editRefusal,
                applicable, inapplicableReason, health, healthReason);
    }

    /** True only when the value is applicable, editable, and operational. */
    public boolean canEdit() {
        return applicable && editable && health == Health.OPERATIONAL;
    }

    /**
     * Deterministic blocking reason with precedence: health -> inapplicable -> editRefusal.
     * Returns null when {@link #canEdit()} is true.
     */
    public Reason blockingReason() {
        if (health != Health.OPERATIONAL) {
            return healthReason != null ? healthReason : Reason.of("value.unhealthy");
        }
        if (!applicable) {
            return inapplicableReason != null ? inapplicableReason : Reason.of("value.not_applicable");
        }
        if (!editable) {
            return editRefusal != null ? editRefusal : Reason.of("value.restricted");
        }
        return null;
    }
}
