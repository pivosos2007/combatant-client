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
}
