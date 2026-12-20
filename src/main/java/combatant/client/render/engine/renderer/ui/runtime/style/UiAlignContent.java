/*
 * This file is part of the Combatant Client distribution.
 * Copyright (c) 2026 pivosos2007.
 *
 * Licensed under the GNU General Public License v3.0.
 */

package combatant.client.render.engine.renderer.ui.runtime.style;

import java.util.Locale;

/** Cross-axis distribution of flex lines in a wrapped container. */
public enum UiAlignContent {
    START,
    CENTER,
    END,
    STRETCH,
    BETWEEN,
    AROUND,
    EVENLY;

    public static UiAlignContent parse(String raw, UiAlignContent fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        return switch (raw.trim().replace('-', '_').toUpperCase(Locale.ROOT)) {
            case "START", "LEFT", "TOP", "FLEX_START" -> START;
            case "CENTER", "MIDDLE" -> CENTER;
            case "END", "RIGHT", "BOTTOM", "FLEX_END" -> END;
            case "STRETCH", "NORMAL" -> STRETCH;
            case "BETWEEN", "SPACE_BETWEEN" -> BETWEEN;
            case "AROUND", "SPACE_AROUND" -> AROUND;
            case "EVENLY", "SPACE_EVENLY" -> EVENLY;
            default -> null;
        };
    }
}
