/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.features.command;

import java.util.Locale;

/** Typed on/off/toggle value accepted by command declarations. */
public enum ToggleState {
    TOGGLE,
    ON,
    OFF;

    public static ToggleState parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "toggle" -> TOGGLE;
            case "on", "true", "enable", "enabled", "1" -> ON;
            case "off", "false", "disable", "disabled", "0" -> OFF;
            default -> null;
        };
    }

    public boolean apply(boolean current) {
        return this == TOGGLE ? !current : this == ON;
    }
}
