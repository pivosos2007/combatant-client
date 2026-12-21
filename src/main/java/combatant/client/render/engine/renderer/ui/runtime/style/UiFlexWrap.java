/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.style;

import java.util.Locale;

/** Multi-line flex wrapping for row and column containers. */
public enum UiFlexWrap {
    NOWRAP,
    WRAP;

    public static UiFlexWrap parse(String raw, UiFlexWrap fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        return switch (raw.trim().replace('-', '_').toLowerCase(Locale.ROOT)) {
            case "nowrap", "no_wrap" -> NOWRAP;
            case "wrap" -> WRAP;
            default -> null;
        };
    }
}
